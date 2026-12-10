package com.autorescue.notification.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.autorescue.notification.domain.OutboxChannel;
import com.autorescue.notification.domain.OutboxMessage;
import com.autorescue.notification.domain.OutboxRetryPolicy;
import com.autorescue.notification.domain.OutboxSender;
import com.autorescue.notification.infra.OutboxRepository;

/**
 * Sends due outbox messages (architecture section 5.3 and 5.4, SD-09; backlog M2-BE-06).
 *
 * One run, in one transaction:
 * 1. Only channels that have a sender are looked at. Messages of other channels are never read, locked or
 *    changed, so they cannot fill the batch and keep deliverable messages waiting (decision D3).
 * 2. Messages whose expires_at has passed become EXPIRED, unsent (decision D4).
 * 3. Up to batch-size due PENDING messages are locked with FOR UPDATE SKIP LOCKED: a second dispatcher
 *    running at the same time skips them instead of sending them again.
 * 4. Just before each send the clock is read again: a message that expired while earlier messages of the
 *    run were being sent becomes EXPIRED instead of being sent late.
 * 5. Each is handed to its sender: delivered = SENT, with the time the sender finished; exception =
 *    retry later (OutboxRetryPolicy), or FAILED after the last attempt. A LinkageError (for example a
 *    missing class) or AssertionError from a sender counts as a failed attempt too, so one bad message
 *    cannot stop every later run. Serious JVM errors (out of memory, stack overflow) are not caught: the
 *    run is undone and nothing is lost.
 * Time comes from the shared Clock, so tests control it. Payloads and error texts are never logged.
 */
@Service
public class OutboxDispatcher {

	private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);

	/** Length of outbox_messages.last_error. */
	static final int MAX_ERROR_LENGTH = 500;

	private final OutboxRepository repository;

	private final Clock clock;

	private final OutboxProperties properties;

	private final Map<OutboxChannel, OutboxSender> senders;

	public OutboxDispatcher(OutboxRepository repository, Clock clock, OutboxProperties properties,
			ObjectProvider<OutboxSender> senders) {
		this.repository = repository;
		this.clock = clock;
		this.properties = properties;
		this.senders = byChannel(senders.orderedStream().toList());
	}

	/** The registered senders, one per channel; a second sender for the same channel is a startup error. */
	static Map<OutboxChannel, OutboxSender> byChannel(List<OutboxSender> senders) {
		Map<OutboxChannel, OutboxSender> byChannel = new EnumMap<>(OutboxChannel.class);
		for (OutboxSender sender : senders) {
			if (byChannel.putIfAbsent(sender.channel(), sender) != null) {
				throw new IllegalStateException("More than one outbox sender for channel " + sender.channel());
			}
		}
		return Collections.unmodifiableMap(byChannel);
	}

	/** Channels that can be delivered now (no channel before M10). */
	public Set<OutboxChannel> supportedChannels() {
		return this.senders.keySet();
	}

	/** One dispatcher run (see the class description). */
	@Transactional
	public OutboxDispatchResult dispatchDue() {
		if (this.senders.isEmpty()) {
			return OutboxDispatchResult.NOTHING;
		}
		Instant now = this.clock.instant();
		List<String> channels = this.senders.keySet().stream().map(Enum::name).toList();
		int expired = this.repository.expireOverdue(channels, now);
		int sent = 0;
		int retried = 0;
		int failed = 0;
		for (OutboxMessage message : this.repository.lockDue(channels, now, this.properties.batchSize())) {
			Instant attemptTime = this.clock.instant();
			if (message.expiresAt() != null && attemptTime.isAfter(message.expiresAt())) {
				this.repository.markExpired(message.id());
				expired++;
				continue;
			}
			int attempt = message.previousAttempts() + 1;
			try {
				this.senders.get(message.channel()).send(message);
				this.repository.markSent(message.id(), attempt, this.clock.instant());
				sent++;
			}
			catch (Exception | LinkageError | AssertionError ex) {
				String error = describe(ex);
				if (OutboxRetryPolicy.isLastAttempt(attempt, this.properties.maxAttempts())) {
					this.repository.markFailed(message.id(), attempt, error);
					failed++;
					log.warn("Outbox message {} ({} {}) FAILED after {} attempts", message.id(), message.channel(),
							message.type(), attempt);
				}
				else {
					this.repository.markForRetry(message.id(), attempt,
							attemptTime.plus(OutboxRetryPolicy.delayAfterFailedAttempt(attempt)), error);
					retried++;
				}
			}
		}
		OutboxDispatchResult result = new OutboxDispatchResult(sent, retried, failed, expired);
		if (result.total() > 0) {
			log.info("Outbox run: {} sent, {} to retry, {} failed, {} expired", sent, retried, failed, expired);
		}
		return result;
	}

	/** Short text for last_error: exception type and message, cut to the column length. */
	static String describe(Throwable ex) {
		String text = ex.getClass().getName() + ((ex.getMessage() != null) ? ": " + ex.getMessage() : "");
		text = text.replace('\u0000', ' '); // PostgreSQL text cannot hold the NUL character
		return (text.length() > MAX_ERROR_LENGTH) ? text.substring(0, MAX_ERROR_LENGTH) : text;
	}

}
