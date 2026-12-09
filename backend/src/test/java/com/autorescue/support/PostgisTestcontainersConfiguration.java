package com.autorescue.support;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;

/**
 * Gives every test that starts the application its own TEMPORARY database: a fresh
 * container of the same image as development and production (ADR-16). Spring connects
 * to it automatically (@ServiceConnection), and Flyway migrates it at startup.
 *
 * The developer's local database (container "autorescue-db" and its data volume) is
 * never used by the tests.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgisTestcontainersConfiguration {

	/** The approved image: PostgreSQL 17 with PostGIS 3.5. */
	public static final DockerImageName POSTGIS_IMAGE = DockerImageName.parse("postgis/postgis:17-3.5")
		.asCompatibleSubstituteFor("postgres");

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgisContainer() {
		return new PostgreSQLContainer(POSTGIS_IMAGE);
	}

}
