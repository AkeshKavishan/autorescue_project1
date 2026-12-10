package com.autorescue.notification.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.autorescue.notification.domain.OutboxRetryPolicy;

/**
 * Settings of the outbox dispatcher (architecture section 5.6), all overridable with environment variables
 * such as AUTORESCUE_OUTBOX_INTERVAL.
 *
 * @param interval pause between two dispatcher runs (default 5 s)
 * @param maxAttempts sending attempts before a message becomes FAILED (default 8)
 * @param batchSize most messages handled in one run (default 50, SD-09)
 * @param dispatcher the background job; switched off in tests that run the dispatcher directly
 */
@ConfigurationProperties("autorescue.outbox")
public record OutboxProperties(@DefaultValue("PT5S") Duration interval,
		@DefaultValue("" + OutboxRetryPolicy.DEFAULT_MAX_ATTEMPTS) int maxAttempts, @DefaultValue("50") int batchSize,
		@DefaultValue Dispatcher dispatcher) {

	public OutboxProperties {
		if (interval.isNegative() || interval.isZero()) {
			throw new IllegalArgumentException("autorescue.outbox.interval must be positive");
		}
		if (maxAttempts < 1) {
			throw new IllegalArgumentException("autorescue.outbox.max-attempts must be at least 1");
		}
		if (batchSize < 1 || batchSize > 1000) {
			throw new IllegalArgumentException("autorescue.outbox.batch-size must be between 1 and 1000");
		}
	}

	/** @param enabled whether the background job runs (default true) */
	public record Dispatcher(@DefaultValue("true") boolean enabled) {

	}

}
