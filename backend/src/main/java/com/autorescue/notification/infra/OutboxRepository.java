package com.autorescue.notification.infra;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.autorescue.notification.domain.OutboxChannel;
import com.autorescue.notification.domain.OutboxMessage;
import com.autorescue.notification.domain.OutboxStatus;

/**
 * SQL for the outbox_messages table (owned by the notification module; created by Flyway V1).
 * Plain parameterised SQL through Spring's JdbcClient (decision D1 of M2-BE-06; NFR-SEC-06: values are
 * always passed as parameters, never built into the SQL text).
 */
@Repository
public class OutboxRepository {

	private final JdbcClient jdbc;

	public OutboxRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Adds one PENDING message, due immediately, with 0 attempts, and returns its id. Runs in the
	 * caller's transaction, so it is saved or undone together with the caller's other changes.
	 */
	public UUID insert(OutboxChannel channel, String type, UUID recipientUserId, UUID notificationId,
			String payloadJson, Instant expiresAt, Instant now) {
		return this.jdbc.sql("""
				INSERT INTO outbox_messages (channel, type, recipient_user_id, notification_id, payload, status,
				                             attempts, next_attempt_at, expires_at, created_at)
				VALUES (:channel, :type, :recipient, :notification, CAST(:payload AS jsonb), :status,
				        0, :now, :expiresAt, :now)
				RETURNING id""")
			.param("channel", channel.name())
			.param("type", type)
			.param("recipient", recipientUserId)
			.param("notification", notificationId)
			.param("payload", payloadJson)
			.param("status", OutboxStatus.PENDING.name())
			.param("now", utc(now))
			.param("expiresAt", (expiresAt != null) ? utc(expiresAt) : null)
			.query(UUID.class)
			.single();
	}

	/**
	 * Marks PENDING messages of the given channels whose expires_at is before now as EXPIRED and returns how
	 * many. Messages another dispatcher has locked are skipped (SKIP LOCKED) and handled in a later run.
	 */
	public int expireOverdue(Collection<String> channels, Instant now) {
		return this.jdbc.sql("""
				UPDATE outbox_messages SET status = 'EXPIRED'
				WHERE id IN (SELECT id FROM outbox_messages
				             WHERE status = 'PENDING' AND channel IN (:channels) AND expires_at < :now
				             FOR UPDATE SKIP LOCKED)""")
			.param("channels", channels)
			.param("now", utc(now))
			.update();
	}

	/**
	 * Locks and returns up to {@code limit} due PENDING messages of the given channels, oldest due first.
	 * FOR UPDATE SKIP LOCKED: rows locked by another dispatcher are skipped, never handed out twice. The locks
	 * last until the caller's transaction ends.
	 */
	public List<OutboxMessage> lockDue(Collection<String> channels, Instant now, int limit) {
		return this.jdbc.sql("""
				SELECT id, channel, type, recipient_user_id, notification_id, payload::text AS payload, attempts,
				       expires_at
				FROM outbox_messages
				WHERE status = 'PENDING' AND channel IN (:channels) AND next_attempt_at <= :now
				  AND (expires_at IS NULL OR expires_at >= :now)
				ORDER BY next_attempt_at, created_at, id
				LIMIT :limit
				FOR UPDATE SKIP LOCKED""")
			.param("channels", channels)
			.param("now", utc(now))
			.param("limit", limit)
			.query(OutboxRepository::message)
			.list();
	}

	/**
	 * Delivered: SENT with the time and the number of attempts it took. last_error keeps the last failure
	 * before success, if there was one, for diagnosis.
	 */
	public void markSent(UUID id, int attempts, Instant now) {
		changeOne(this.jdbc.sql("""
				UPDATE outbox_messages SET status = 'SENT', attempts = :attempts, sent_at = :now
				WHERE id = :id AND status = 'PENDING'""")
			.param("attempts", attempts)
			.param("now", utc(now))
			.param("id", id)
			.update());
	}

	/** Failed, will be tried again at {@code nextAttemptAt}; stays PENDING. */
	public void markForRetry(UUID id, int attempts, Instant nextAttemptAt, String error) {
		changeOne(this.jdbc.sql("""
				UPDATE outbox_messages SET attempts = :attempts, next_attempt_at = :next, last_error = :error
				WHERE id = :id AND status = 'PENDING'""")
			.param("attempts", attempts)
			.param("next", utc(nextAttemptAt))
			.param("error", error)
			.param("id", id)
			.update());
	}

	/** Expired while waiting in a run (checked just before its send): EXPIRED, never sent. */
	public void markExpired(UUID id) {
		changeOne(this.jdbc.sql("""
				UPDATE outbox_messages SET status = 'EXPIRED'
				WHERE id = :id AND status = 'PENDING'""")
			.param("id", id)
			.update());
	}

	/** Failed its last allowed attempt: FAILED, never tried again. */
	public void markFailed(UUID id, int attempts, String error) {
		changeOne(this.jdbc.sql("""
				UPDATE outbox_messages SET status = 'FAILED', attempts = :attempts, last_error = :error
				WHERE id = :id AND status = 'PENDING'""")
			.param("attempts", attempts)
			.param("error", error)
			.param("id", id)
			.update());
	}

	private static void changeOne(int rows) {
		if (rows != 1) {
			throw new IllegalStateException("Expected to change 1 locked PENDING outbox message, changed " + rows);
		}
	}

	private static OutboxMessage message(ResultSet row, int rowNumber) throws SQLException {
		OffsetDateTime expiresAt = row.getObject("expires_at", OffsetDateTime.class);
		return new OutboxMessage(row.getObject("id", UUID.class), OutboxChannel.valueOf(row.getString("channel")),
				row.getString("type"), row.getObject("recipient_user_id", UUID.class),
				row.getObject("notification_id", UUID.class), row.getString("payload"), row.getInt("attempts"),
				(expiresAt != null) ? expiresAt.toInstant() : null);
	}

	private static OffsetDateTime utc(Instant instant) {
		return instant.atOffset(ZoneOffset.UTC);
	}

}
