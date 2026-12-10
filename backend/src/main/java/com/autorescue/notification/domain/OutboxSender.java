package com.autorescue.notification.domain;

/**
 * Delivers outbox messages of one channel, for example push through Firebase (M10-NOT-01) or email (M10).
 * There are no senders yet (M2-BE-06 is the skeleton): messages of a channel without a sender simply wait.
 *
 * Returning normally means "delivered". Throwing any exception means "this attempt failed": the dispatcher
 * schedules a retry (OutboxRetryPolicy) or, after the last attempt, marks the message FAILED. A LinkageError
 * or AssertionError counts as a failed attempt too. Serious JVM errors (out of memory, stack overflow) stop
 * the whole run, which is then undone and repeated later.
 *
 * Rules for implementations:
 * - Never take part in the dispatcher's database transaction: no @Transactional, no writes through the
 *   application's DataSource. A sender that marks that transaction rollback-only would undo the whole
 *   run, again and again. Talk only to the outside service (Firebase, email).
 * - Never log the payload or the recipient's details (NFR-PRIV-02); the message id is fine.
 * - Include the message id in what is delivered, so the app can ignore a duplicate (at-least-once).
 */
public interface OutboxSender {

	/** The channel this sender delivers. At most one sender per channel. */
	OutboxChannel channel();

	/** Delivers one message, or throws if this attempt failed. */
	void send(OutboxMessage message) throws Exception;

}
