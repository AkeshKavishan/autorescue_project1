package com.autorescue.common.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * The public health check (M2-BE-05, architecture §5.1 and §5.7), with the shared settings that
 * production also uses: /actuator/health answers UP and shows nothing else; every other Actuator
 * address does not exist. Also proves the tests use their temporary database, never infra/.env or
 * the developer's local database ("test" profile = Testcontainers, set up in code).
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class HealthCheckTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private ConfigurableEnvironment environment;

	@Autowired
	private DataSource dataSource;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
	}

	@Test
	void healthIsUpAndShowsOnlyTheStatus() throws Exception {
		MockHttpServletResponse response = get("/actuator/health");

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(new ObjectMapper().readValue(response.getContentAsString(), Map.class))
			.isEqualTo(Map.of("status", "UP"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/actuator", "/actuator/env", "/actuator/beans", "/actuator/info", "/actuator/configprops",
			"/actuator/mappings", "/actuator/loggers", "/actuator/heapdump", "/actuator/health/liveness",
			"/actuator/health/readiness" })
	void noOtherActuatorAddressExists(String url) throws Exception {
		assertThat(get(url).getStatus()).isEqualTo(404);
	}

	@Test
	void testsUseTheirTemporaryDatabaseNeverTheLocalOne() throws Exception {
		assertThat(this.environment.getActiveProfiles()).doesNotContain("dev", "prod");
		assertThat(this.environment.getPropertySources().stream().map((source) -> source.getName()))
			.noneMatch((name) -> name.contains(".env"));
		try (Connection connection = this.dataSource.getConnection()) {
			assertThat(connection.getMetaData().getURL()).doesNotContain("/autorescue");
		}
	}

	private MockHttpServletResponse get(String url) throws Exception {
		return this.mvc.perform(MockMvcRequestBuilders.get(url)).andReturn().getResponse();
	}

}
