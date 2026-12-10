package com.autorescue.notification.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One outbox message, as the dispatcher hands it to an {@link OutboxSender}.
 *
 * @param id unique id; senders include it so the app can ignore a duplicate (at-least-once delivery)
 * @param channel PUSH or EMAIL
 * @param type what the message is about
 * @param recipientUserId the user who receives it
 * @param notificationId the in-app notification it belongs to, or null
 * @param payloadJson the content, as a JSON object text (may hold personal data: never log it)
 * @param previousAttempts sending attempts made before this one (0 the first time)
 * @param expiresAt do not send after this time, or null
 */
public record OutboxMessage(UUID id, OutboxChannel channel, String type, UUID recipientUserId, UUID notificationId,
		String payloadJson, int previousAttempts, Instant expiresAt) {

}
