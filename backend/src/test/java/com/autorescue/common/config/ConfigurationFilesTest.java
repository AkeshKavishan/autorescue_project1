package com.autorescue.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * The configuration files themselves (M2-BE-05): what each profile does, and that no file holds a
 * secret value (only ${...} references to environment variables; ADR-11, NFR-SEC-08).
 */
class ConfigurationFilesTest {

	private static final Path RESOURCES = Path.of("src", "main", "resources");

	@Test
	void sharedSettingsExposeOnlyThePublicHealthCheckAndForbidFlywayClean() throws IOException {
		PropertySource<?> shared = load("application.yml");

		assertThat(shared.getProperty("management.endpoints.access.default")).isEqualTo("none");
		assertThat(shared.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health");
		assertThat(shared.getProperty("management.endpoints.web.discovery.enabled")).isEqualTo(false);
		assertThat(shared.getProperty("management.endpoint.health.access")).isEqualTo("read-only");
		assertThat(shared.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
		assertThat(shared.getProperty("management.endpoint.health.probes.enabled")).isEqualTo(false);
		assertThat(shared.getProperty("spring.flyway.clean-disabled")).isEqualTo(true);
		assertThat(shared.getProperty("spring.flyway.baseline-on-migrate")).isNull();
		assertThat(shared.getProperty("spring.datasource.url")).as("no database without a profile").isNull();
		assertThat(shared.getProperty("server.address")).as("the server address is chosen per profile").isNull();
	}

	@Test
	void devProfileUsesTheLocalDatabaseFromInfraDotEnvAndKeepsTheApiDocumentation() throws IOException {
		PropertySource<?> dev = load("application-dev.yml");

		assertThat(dev.getProperty("spring.config.import")).isEqualTo("optional:file:../infra/.env[.properties]");
		assertThat(dev.getProperty("spring.datasource.url"))
			.isEqualTo("${DB_URL:jdbc:postgresql://localhost:${POSTGRES_PORT:5432}/${POSTGRES_DB:autorescue}}");
		assertThat(dev.getProperty("spring.datasource.username")).isEqualTo("${DB_USERNAME:${POSTGRES_USER}}");
		assertThat(dev.getProperty("spring.datasource.password")).isEqualTo("${DB_PASSWORD:${POSTGRES_PASSWORD}}");
		assertThat(dev.getProperty("management.endpoint.health.show-details")).isEqualTo("always");
		assertThat(dev.getProperty("server.address")).as("dev server reachable only from this PC").isEqualTo("127.0.0.1");
		// M2-BE-04 switches kept
		assertThat(dev.getProperty("springdoc.api-docs.enabled")).isEqualTo(true);
		assertThat(dev.getProperty("springdoc.swagger-ui.enabled")).isEqualTo(true);
	}

	@Test
	void prodProfileTakesTheDatabaseOnlyFromEnvironmentVariables() throws IOException {
		PropertySource<?> prod = load("application-prod.yml");

		assertThat(prod.getProperty("spring.datasource.url")).isEqualTo("${DB_URL}");
		assertThat(prod.getProperty("spring.datasource.username")).isEqualTo("${DB_USERNAME}");
		assertThat(prod.getProperty("spring.datasource.password")).isEqualTo("${DB_PASSWORD}");
		assertThat(prod.getProperty("server.address")).as("dev-only localhost binding not in prod").isNull();
		assertThat(ProductionSettingsCheck.REQUIRED).containsExactly("DB_URL", "DB_USERNAME", "DB_PASSWORD");
	}

	@Test
	void noConfigurationFileContainsASecretValue() throws IOException {
		List<String> problems = new ArrayList<>();
		List<Path> files;
		try (Stream<Path> list = Files.list(RESOURCES)) {
			files = list.filter((file) -> file.getFileName().toString().matches("application.*\\.ya?ml")).toList();
		}
		assertThat(files).hasSizeGreaterThanOrEqualTo(3);
		for (Path file : files) {
			EnumerablePropertySource<?> source = (EnumerablePropertySource<?>) load(file.getFileName().toString());
			for (String name : source.getPropertyNames()) {
				String lower = name.toLowerCase(Locale.ROOT);
				boolean secret = lower.contains("password") || lower.contains("secret") || lower.contains("token")
						|| lower.contains("credential") || lower.contains("api-key");
				Object value = source.getProperty(name);
				if (secret && !(value instanceof String text && text.startsWith("${"))) {
					problems.add(file.getFileName() + ": " + name + " is not a ${...} reference");
				}
			}
		}
		assertThat(problems).isEmpty();
	}

	private static PropertySource<?> load(String fileName) throws IOException {
		List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(fileName,
				new FileSystemResource(RESOURCES.resolve(fileName)));
		assertThat(sources).hasSize(1);
		return sources.get(0);
	}

}
