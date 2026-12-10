package com.autorescue.notification.domain;

/**
 * How an outbox message is delivered (column outbox_messages.channel, docs/03-database.md section 3.4).
 * The senders for each channel arrive later (push: M10-NOT-01, email: M10).
 */
public enum OutboxChannel {

	/** Push notification to the recipient's phones (Firebase Cloud Messaging). */
	PUSH,

	/** Email, for example the password-reset link. */
	EMAIL

}
