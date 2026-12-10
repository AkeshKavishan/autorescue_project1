package com.autorescue.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Switches on Spring's scheduled jobs (architecture section 5.4, ADR-08: Spring @Scheduled jobs with
 * SKIP LOCKED). The first job is the outbox dispatcher (M2-BE-06); each job can be switched off by its
 * own setting, for example in tests.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfig {

}
