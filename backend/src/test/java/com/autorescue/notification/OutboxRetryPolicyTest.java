package com.autorescue.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.autorescue.notification.domain.OutboxRetryPolicy;

/** The approved retry rule (M2-BE-06 decision D2), checked without a database. */
class OutboxRetryPolicyTest {

	@Test
	void waitsAfterFailedAttemptsOneToSevenAreExactlyTheApprovedDelays() {
		List<Duration> approved = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(10),
				Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(2), Duration.ofHours(4));

		for (int attempt = 1; attempt <= 7; attempt++) {
			assertThat(OutboxRetryPolicy.delayAfterFailedAttempt(attempt)).as("after attempt " + attempt)
				.isEqualTo(approved.get(attempt - 1));
		}
		assertThat(approved.stream().reduce(Duration.ZERO, Duration::plus))
			.as("time from attempt 1 to attempt 8")
			.isEqualTo(Duration.ofHours(7).plusMinutes(42).plusSeconds(30));
	}

	@Test
	void attemptEightOfEightIsTheLast() {
		assertThat(OutboxRetryPolicy.DEFAULT_MAX_ATTEMPTS).isEqualTo(8);
		for (int attempt = 1; attempt <= 7; attempt++) {
			assertThat(OutboxRetryPolicy.isLastAttempt(attempt, 8)).as("attempt " + attempt).isFalse();
		}
		assertThat(OutboxRetryPolicy.isLastAttempt(8, 8)).isTrue();
	}

	@Test
	void aLargerConfiguredMaximumKeepsTheLongestDelay() {
		assertThat(OutboxRetryPolicy.delayAfterFailedAttempt(8)).isEqualTo(Duration.ofHours(4));
		assertThat(OutboxRetryPolicy.delayAfterFailedAttempt(20)).isEqualTo(Duration.ofHours(4));
	}

	@Test
	void attemptsAreCountedFromOne() {
		assertThatIllegalArgumentException().isThrownBy(() -> OutboxRetryPolicy.delayAfterFailedAttempt(0));
		assertThatIllegalArgumentException().isThrownBy(() -> OutboxRetryPolicy.isLastAttempt(0, 8));
	}

}
