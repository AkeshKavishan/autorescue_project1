package com.autorescue.common.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The health check really depends on the database (M2-BE-05): when the database cannot be reached,
 * /actuator/health answers DOWN with HTTP 503. No database runs for this test: the address points
 * to a closed port on this computer, and Flyway is switched off so the application can start.
 */
@SpringBootTest(properties = { "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/unreachable",
		"spring.flyway.enabled=false", "spring.sql.init.mode=never",
		"spring.datasource.hikari.connection-timeout=1000" })
class HealthWhenDatabaseIsDownTest {

	@Autowired
	private WebApplicationContext context;

	@Test
	void healthIsDownWithStatus503() throws Exception {
		MockHttpServletResponse response = MockMvcBuilders.webAppContextSetup(this.context)
			.build()
			.perform(MockMvcRequestBuilders.get("/actuator/health"))
			.andReturn()
			.getResponse();

		assertThat(response.getStatus()).isEqualTo(503);
		assertThat(new ObjectMapper().readValue(response.getContentAsString(), Map.class))
			.isEqualTo(Map.of("status", "DOWN"));
	}

}
