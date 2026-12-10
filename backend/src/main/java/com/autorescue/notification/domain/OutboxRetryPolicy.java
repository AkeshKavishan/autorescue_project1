package com.autorescue.notification.domain;

import java.time.Duration;
import java.util.List;

/**
 * When a failed outbox message is tried again (architecture section 5.3; decision D2 of M2-BE-06).
 *
 * Counting: the first sending try is attempt 1. After failed attempt 1 to 7 the next try waits 30 s, 2 min,
 * 10 min, 30 min, 1 h, 2 h and 4 h. Attempt 8 is the last one (autorescue.outbox.max-attempts = 8): if it
 * fails too, the message becomes FAILED. So at most 8 attempts, the last about 7 h 42 min after the first.
 */
public final class OutboxRetryPolicy {

	/** Default maximum number of sending attempts (architecture section 5.6). */
	public static final int DEFAULT_MAX_ATTEMPTS = 8;

	/** Wait after failed attempt 1, 2, ... 7 (index 0 is the wait after attempt 1). */
	public static final List<Duration> DELAYS = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2),
			Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(2),
			Duration.ofHours(4));

	private OutboxRetryPolicy() {
	}

	/** True when the given attempt (1 = first) was the last one allowed. */
	public static boolean isLastAttempt(int attempt, int maxAttempts) {
		checkAttempt(attempt);
		return attempt >= maxAttempts;
	}

	/**
	 * How long to wait after the given failed attempt (1 = first). Should a larger maximum ever be
	 * configured, attempts after the seventh keep waiting the longest delay (4 h).
	 */
	public static Duration delayAfterFailedAttempt(int attempt) {
		checkAttempt(attempt);
		return DELAYS.get(Math.min(attempt, DELAYS.size()) - 1);
	}

	private static void checkAttempt(int attempt) {
		if (attempt < 1) {
			throw new IllegalArgumentException("attempts are counted from 1");
		}
	}

}
