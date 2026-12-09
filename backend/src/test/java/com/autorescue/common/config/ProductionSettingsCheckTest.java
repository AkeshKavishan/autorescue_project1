package com.autorescue.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.mock.env.MockEnvironment;

import com.autorescue.AutoRescueApplication;

/**
 * Profile prod refuses to start without its secrets (architecture §5.6, M2-BE-05), and its error
 * message names the missing variables without ever showing a value.
 */
class ProductionSettingsCheckTest {

	@Test
	void prodProfileDoesNotStartWithoutTheDatabaseSettings() {
		SpringApplicationBuilder prod = new SpringApplicationBuilder(AutoRescueApplication.class).profiles("prod")
			.web(WebApplicationType.NONE);

		assertThatThrownBy(prod::run).satisfies((error) -> assertThat(NestedExceptionUtils.getMostSpecificCause(error))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("missing required environment variable(s): DB_URL, DB_USERNAME, DB_PASSWORD"));
	}

	@Test
	void onlyTheMissingNamesAreReportedNeverTheValues() {
		MockEnvironment environment = new MockEnvironment().withProperty("DB_URL", "jdbc:postgresql://db-host/name")
			.withProperty("DB_USERNAME", "app-user-name")
			.withProperty("DB_PASSWORD", " ");

		assertThatThrownBy(() -> ProductionSettingsCheck.verify(environment)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("variable(s): DB_PASSWORD.")
			.satisfies((error) -> assertThat(error.getMessage()).doesNotContain("db-host", "app-user-name"));
	}

	@Test
	void allSettingsPresentIsAccepted() {
		MockEnvironment environment = new MockEnvironment().withProperty("DB_URL", "u")
			.withProperty("DB_USERNAME", "n")
			.withProperty("DB_PASSWORD", "p");

		assertThatNoException().isThrownBy(() -> ProductionSettingsCheck.verify(environment));
	}

}
