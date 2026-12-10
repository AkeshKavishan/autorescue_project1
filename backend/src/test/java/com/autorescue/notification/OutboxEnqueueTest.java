package com.autorescue.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.autorescue.db.support.TestData;
import com.autorescue.notification.application.NewOutboxMessage;
import com.autorescue.notification.application.OutboxService;
import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Backlog M2-BE-06, batch 1: "message written in same tx" and "test with rollback writes nothing"
 * (architecture section 5.3, ADR-07, SD-09). Runs the real application on a temporary database.
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class OutboxEnqueueTest {

	@Autowired
	private OutboxService outbox;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private DataSource dataSource;

	private UUID user;

	@BeforeEach
	void createRecipient() throws Exception {
		try (Connection connection = this.dataSource.getConnection()) {
			this.user = new TestData(connection).userWithEmail("CUSTOMER",
					"outbox-" + UUID.randomUUID() + "@test.autorescue.invalid");
		}
	}

	@Test
	void messageIsSavedTogetherWithTheBusinessChange() {
		UUID id = this.transaction.execute((status) -> {
			renameUser("Changed in the same transaction");
			return this.outbox.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("a", 1)));
		});

		assertThat(userName()).isEqualTo("Changed in the same transaction");
		assertThat(messagesForUser()).containsExactly(id);
	}

	@Test
	void rollbackWritesNothing() {
		this.transaction.executeWithoutResult((status) -> {
			renameUser("Must be undone");
			this.outbox.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("a", 1)));
			status.setRollbackOnly();
		});

		assertThat(userName()).isEqualTo("Test User");
		assertThat(messagesForUser()).isEmpty();
	}

	@Test
	void failureLaterInTheSameTransactionAlsoRemovesTheMessage() {
		assertThatThrownBy(() -> this.transaction.executeWithoutResult((status) -> {
			this.outbox.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("a", 1)));
			throw new IllegalStateException("business rule failed after the message was queued");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(messagesForUser()).isEmpty();
	}

	@Test
	void enqueueOutsideATransactionIsRefused() {
		assertThatThrownBy(() -> this.outbox
			.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("a", 1))))
			.isInstanceOf(IllegalTransactionStateException.class);

		assertThat(messagesForUser()).isEmpty();
	}

	@Test
	void payloadIsStoredAsJson() {
		Map<String, Object> payload = Map.of("requestId", "3f2b-…", "title", "Mechanic \"on the way\" ✓",
				"name", "ශ්‍රී ලංකා", "eta", Map.of("minutes", 12), "ids", List.of(1, 2, 3));

		UUID id = this.transaction.execute((status) -> this.outbox
			.enqueue(NewOutboxMessage.push("JOB_ON_THE_WAY", this.user, null, payload)));

		String stored = this.jdbc.sql("SELECT payload::text FROM outbox_messages WHERE id = :id")
			.param("id", id)
			.query(String.class)
			.single();
		String kind = this.jdbc.sql("SELECT jsonb_typeof(payload) FROM outbox_messages WHERE id = :id")
			.param("id", id)
			.query(String.class)
			.single();
		Integer minutes = this.jdbc.sql("SELECT (payload->'eta'->>'minutes')::int FROM outbox_messages WHERE id = :id")
			.param("id", id)
			.query(Integer.class)
			.single();
		assertThat(kind).isEqualTo("object");
		assertThat(minutes).isEqualTo(12);
		assertThat(JsonMapper.builder().build().readValue(stored, Map.class)).isEqualTo(payload);
	}

	@Test
	void newMessageIsPendingDueNowWithNoAttempts() {
		Instant before = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		UUID id = this.transaction.execute((status) -> this.outbox
			.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("a", 1))));
		Instant after = Instant.now().plusMillis(1);

		Map<String, Object> row = this.jdbc.sql("""
				SELECT channel, type, recipient_user_id, notification_id, status, attempts, next_attempt_at,
				       created_at, expires_at, last_error, sent_at
				FROM outbox_messages WHERE id = :id""").param("id", id).query().singleRow();
		assertThat(row).containsEntry("channel", "PUSH")
			.containsEntry("type", "REQUEST_ACCEPTED")
			.containsEntry("recipient_user_id", this.user)
			.containsEntry("status", "PENDING");
		assertThat(((Number) row.get("attempts")).intValue()).isZero();
		assertThat(row.get("notification_id")).isNull();
		assertThat(row.get("expires_at")).isNull();
		assertThat(row.get("last_error")).isNull();
		assertThat(row.get("sent_at")).isNull();
		Instant due = instant(row.get("next_attempt_at"));
		assertThat(due).isBetween(before, after);
		assertThat(instant(row.get("created_at"))).isEqualTo(due);
	}

	@Test
	void emailKeepsItsExpiryTime() {
		Instant expires = Instant.parse("2030-01-01T10:30:00Z");

		UUID id = this.transaction.execute((status) -> this.outbox
			.enqueue(NewOutboxMessage.email("PASSWORD_RESET", this.user, Map.of("link", "https://x.invalid/r"),
					expires)));

		Map<String, Object> row = this.jdbc.sql("SELECT channel, expires_at FROM outbox_messages WHERE id = :id")
			.param("id", id)
			.query()
			.singleRow();
		assertThat(row).containsEntry("channel", "EMAIL");
		assertThat(instant(row.get("expires_at"))).isEqualTo(expires);
	}

	@Test
	void invalidMessagesAreRefusedBeforeReachingTheDatabase() {
		assertThatIllegalArgumentException().isThrownBy(() -> NewOutboxMessage.push(" ", this.user, null, Map.of()));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> NewOutboxMessage.push("X".repeat(41), this.user, null, Map.of()));
		assertThatThrownBy(() -> NewOutboxMessage.push("OK", null, null, Map.of()))
			.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> NewOutboxMessage.push("OK", this.user, null, null))
			.isInstanceOf(NullPointerException.class);
	}

	@Test
	@SuppressWarnings("unchecked")
	void laterChangesToTheCallersObjectsCannotChangeTheMessage() {
		List<Object> ids = new ArrayList<>(List.of(1, 2));
		Map<String, Object> eta = new HashMap<>(Map.of("minutes", 12));
		Map<String, Object> payload = new HashMap<>(Map.of("title", "Before", "ids", ids, "eta", eta));
		NewOutboxMessage message = NewOutboxMessage.push("JOB_ON_THE_WAY", this.user, null, payload);

		payload.put("title", "After");
		payload.put("extra", true);
		ids.add(3);
		eta.put("minutes", 99);
		assertThatThrownBy(() -> ((Map<String, Object>) message.payload()).put("x", 1))
			.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> ((List<Object>) message.payload().get("ids")).add(4))
			.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> ((Map<String, Object>) message.payload().get("eta")).put("minutes", 1))
			.isInstanceOf(UnsupportedOperationException.class);

		UUID id = this.transaction.execute((status) -> this.outbox.enqueue(message));

		String stored = this.jdbc.sql("SELECT payload::text FROM outbox_messages WHERE id = :id")
			.param("id", id)
			.query(String.class)
			.single();
		assertThat(JsonMapper.builder().build().readValue(stored, Map.class))
			.isEqualTo(Map.of("title", "Before", "ids", List.of(1, 2), "eta", Map.of("minutes", 12)));
	}

	@Test
	@SuppressWarnings({ "unchecked", "rawtypes" })
	void payloadMayOnlyContainJsonValues() {
		Map<String, Object> withNull = new HashMap<>();
		withNull.put("x", null);
		List<Map<String, ?>> refused = List.of(Map.of("when", Instant.now()), Map.of("x", Double.NaN),
				Map.of("x", Float.POSITIVE_INFINITY), withNull, (Map) Map.of(1, "number key"),
				Map.of("x", new Object()), Map.of("list", Arrays.asList(1, null)), Map.of("arr", new int[] { 1 }));
		for (Map<String, ?> payload : refused) {
			assertThatIllegalArgumentException().as(payload.toString())
				.isThrownBy(() -> NewOutboxMessage.push("OK", this.user, null, payload));
		}

		UUID requestId = UUID.randomUUID();
		assertThat(NewOutboxMessage.push("OK", this.user, null, Map.of("requestId", requestId)).payload()
			.get("requestId")).as("a UUID is stored as its text").isEqualTo(requestId.toString());
	}

	private void renameUser(String name) {
		this.jdbc.sql("UPDATE users SET full_name = :name WHERE id = :id")
			.param("name", name)
			.param("id", this.user)
			.update();
	}

	private String userName() {
		return this.jdbc.sql("SELECT full_name FROM users WHERE id = :id")
			.param("id", this.user)
			.query(String.class)
			.single();
	}

	private List<UUID> messagesForUser() {
		return this.jdbc.sql("SELECT id FROM outbox_messages WHERE recipient_user_id = :id")
			.param("id", this.user)
			.query(UUID.class)
			.list();
	}

	private static Instant instant(Object timestamp) {
		if (timestamp instanceof OffsetDateTime offset) {
			return offset.toInstant();
		}
		return ((java.sql.Timestamp) timestamp).toInstant();
	}

}
