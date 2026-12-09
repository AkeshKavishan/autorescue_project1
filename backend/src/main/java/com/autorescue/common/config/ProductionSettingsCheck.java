package com.autorescue.common.config;

import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * Architecture §5.6: secrets come only from environment variables, and "the app refuses to start
 * in prod without them" (M2-BE-05).
 *
 * The check runs before any other part of the application is created, so a missing setting stops the
 * start-up at once, with one clear message that names the missing variables (never any values).
 * M2-BE-05 requires the database settings. Later tasks add their own secrets to REQUIRED:
 * AUTORESCUE_JWT_SECRET (M3-AU-02), FCM_CREDENTIALS and MAIL_API_KEY (M10).
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class ProductionSettingsCheck {

	/** Environment variables the prod profile needs (see application-prod.yml). */
	public static final List<String> REQUIRED = List.of("DB_URL", "DB_USERNAME", "DB_PASSWORD");

	@Bean
	static BeanFactoryPostProcessor requireProductionSettings(Environment environment) {
		return (beanFactory) -> verify(environment);
	}

	/** Throws if a required setting is missing or empty; the message lists names only. */
	static void verify(Environment environment) {
		List<String> missing = REQUIRED.stream().filter((name) -> !StringUtils.hasText(environment.getProperty(name))).toList();
		if (!missing.isEmpty()) {
			throw new IllegalStateException("Profile prod: missing required environment variable(s): "
					+ String.join(", ", missing) + ". Set them on the server; secrets are never stored in files.");
		}
	}

}
