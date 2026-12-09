package com.autorescue.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * "Swagger UI only in dev profile" (M2-BE-04, decision D3): without the dev profile, which includes
 * production, none of the documentation addresses exist, nor the Swagger UI files themselves
 * (/webjars/swagger-ui/...). The dev profile file switches them on.
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class ApiDocumentationOffByDefaultTest {

	@Autowired
	private WebApplicationContext context;

	@ParameterizedTest
	@ValueSource(strings = { "/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html",
			"/api-contract/openapi.yaml", "/webjars/swagger-ui/index.html", "/webjars/swagger-ui/5.35.1/index.html",
			"/webjars/swagger-ui/swagger-initializer.js" })
	void documentationAddressesDoNotExistByDefault(String url) throws Exception {
		MockMvc mvc = MockMvcBuilders.webAppContextSetup(this.context).build();

		assertThat(mvc.perform(MockMvcRequestBuilders.get(url)).andReturn().getResponse().getStatus()).isEqualTo(404);
	}

	@Test
	void devProfileSwitchesTheDocumentationOn() throws Exception {
		List<PropertySource<?>> dev = new YamlPropertySourceLoader().load("dev",
				new ClassPathResource("application-dev.yml"));

		assertThat(dev).hasSize(1);
		assertThat(dev.get(0).getProperty("springdoc.api-docs.enabled")).isEqualTo(true);
		assertThat(dev.get(0).getProperty("springdoc.swagger-ui.enabled")).isEqualTo(true);
	}

}
