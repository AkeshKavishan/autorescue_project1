package com.autorescue.notification.domain;

/**
 * Life of an outbox message (column outbox_messages.status; architecture section 5.3, SD-09).
 * PENDING is the only state the dispatcher works on; the other three are final.
 */
public enum OutboxStatus {

	/** Waiting to be sent, or waiting for its next retry (next_attempt_at). */
	PENDING,

	/** Delivered; sent_at is set (the database enforces this). */
	SENT,

	/** Gave up after the maximum number of attempts (autorescue.outbox.max-attempts). */
	FAILED,

	/** Not sent because its expires_at had passed (for example an old password-reset link). */
	EXPIRED

}
