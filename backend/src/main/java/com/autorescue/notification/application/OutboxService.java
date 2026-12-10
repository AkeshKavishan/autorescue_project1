package com.autorescue.notification.application;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.autorescue.notification.infra.OutboxRepository;

/**
 * The transactional outbox (architecture section 5.3, ADR-07, SD-09; backlog M2-BE-06).
 *
 * A service that changes business data calls {@link #enqueue} INSIDE its own transaction. The message
 * is then saved together with the change, or undone together with it: it is never sent for a change
 * that was rolled back, and never lost once the change is committed. A separate dispatcher sends it
 * later (batch 2).
 */
@Service
public class OutboxService {

	private static final Logger log = LoggerFactory.getLogger(OutboxService.class);

	private final OutboxRepository repository;

	private final JsonMapper json;

	private final Clock clock;

	public OutboxService(OutboxRepository repository, JsonMapper json, Clock clock) {
		this.repository = repository;
		this.json = json;
		this.clock = clock;
	}

	/**
	 * Records a message for delivery and returns its id.
	 *
	 * MANDATORY: there must already be a transaction (the caller's). Without one Spring refuses the call
	 * with IllegalTransactionStateException, because a message saved on its own could be sent for a change
	 * that is later rolled back.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public UUID enqueue(NewOutboxMessage message) {
		UUID id = this.repository.insert(message.channel(), message.type(), message.recipientUserId(),
				message.notificationId(), this.json.writeValueAsString(message.payload()), message.expiresAt(),
				this.clock.instant());
		// Ids and type only: the payload may hold personal data or a reset link (NFR-PRIV-02).
		log.debug("Outbox message {} queued: {} {}", id, message.channel(), message.type());
		return id;
	}

}
