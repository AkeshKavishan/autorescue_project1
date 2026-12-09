package com.autorescue.common.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * "Health returns UP with DB check" (backlog M2-BE-05): with details switched on, as in the dev
 * profile, the health answer shows that the PostgreSQL database itself was checked and is UP.
 */
@SpringBootTest(properties = "management.endpoint.health.show-details=always")
@Import(PostgisTestcontainersConfiguration.class)
class HealthDatabaseCheckTest {

	@Autowired
	private WebApplicationContext context;

	@Test
	@SuppressWarnings("unchecked")
	void healthIncludesAWorkingDatabaseCheck() throws Exception {
		MockHttpServletResponse response = MockMvcBuilders.webAppContextSetup(this.context)
			.build()
			.perform(MockMvcRequestBuilders.get("/actuator/health"))
			.andReturn()
			.getResponse();

		assertThat(response.getStatus()).isEqualTo(200);
		Map<String, Object> health = new ObjectMapper().readValue(response.getContentAsString(), Map.class);
		Map<String, Object> db = (Map<String, Object>) ((Map<String, Object>) health.get("components")).get("db");
		assertThat(health.get("status")).isEqualTo("UP");
		assertThat(db.get("status")).isEqualTo("UP");
		assertThat((Map<String, Object>) db.get("details")).containsEntry("database", "PostgreSQL");
	}

}
