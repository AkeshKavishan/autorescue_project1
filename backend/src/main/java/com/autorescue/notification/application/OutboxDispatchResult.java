package com.autorescue.notification.application;

/**
 * What one dispatcher run did.
 *
 * @param sent messages delivered (now SENT)
 * @param retried failed attempts that will be tried again later (still PENDING)
 * @param failed messages that failed their last attempt (now FAILED)
 * @param expired messages whose expires_at had passed (now EXPIRED, not sent)
 */
public record OutboxDispatchResult(int sent, int retried, int failed, int expired) {

	/** A run that found nothing to do. */
	public static final OutboxDispatchResult NOTHING = new OutboxDispatchResult(0, 0, 0, 0);

	/** Messages this run changed. */
	public int total() {
		return this.sent + this.retried + this.failed + this.expired;
	}

}
