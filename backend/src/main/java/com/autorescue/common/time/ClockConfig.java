package com.autorescue.common.time;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One clock for the whole application (see package-info): code asks this Clock for "now" instead of
 * calling Instant.now() itself, so tests can control time. Always UTC, like the database
 * (timestamptz); local Sri Lanka time is only used for display and opening hours.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
