package com.autorescue.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.contract.ApiContract;
import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * With the documentation switched ON (as in the dev profile), the backend serves (M2-BE-04):
 * - /v3/api-docs: the OpenAPI 3.1 document generated from the code, with the contract's title,
 *   version and login scheme;
 * - /api-contract/openapi.yaml: the approved contract, byte for byte;
 * - the Swagger UI, offering both documents.
 * A temporary database is used (the application needs one to start); never the local one.
 */
@SpringBootTest(properties = { DocsSwitchedOn.API_DOCS, DocsSwitchedOn.SWAGGER_UI })
@Import(PostgisTestcontainersConfiguration.class)
class ApiDocumentationTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mvc;

	@BeforeEach
	void createMockMvc() {
		this.mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
	}

	@Test
	void generatedDocumentIsOpenApi31WithTheContractsTitleVersionAndLogin() throws Exception {
		MockHttpServletResponse response = get("/v3/api-docs");
		assertThat(response.getStatus()).isEqualTo(200);
		OpenAPI generated = ApiContract.readGenerated(response.getContentAsString());
		OpenAPI approved = ApiContract.readApproved();

		assertThat(generated.getOpenapi()).isEqualTo(approved.getOpenapi()).startsWith("3.1");
		assertThat(generated.getInfo().getTitle()).isEqualTo(approved.getInfo().getTitle());
		assertThat(generated.getInfo().getVersion()).isEqualTo(approved.getInfo().getVersion());
		var approvedScheme = approved.getComponents().getSecuritySchemes().get(OpenApiConfig.BEARER_AUTH);
		var generatedScheme = generated.getComponents().getSecuritySchemes().get(OpenApiConfig.BEARER_AUTH);
		assertThat(generatedScheme.getType()).isEqualTo(approvedScheme.getType());
		assertThat(generatedScheme.getScheme()).isEqualTo(approvedScheme.getScheme());
		assertThat(generatedScheme.getBearerFormat()).isEqualTo(approvedScheme.getBearerFormat());
		assertThat(generated.getSecurity()).isEqualTo(approved.getSecurity());
	}

	@Test
	void approvedContractIsServedUnchanged() throws Exception {
		MockHttpServletResponse response = get("/api-contract/openapi.yaml");

		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(response.getContentAsByteArray()).isEqualTo(Files.readAllBytes(ApiContract.APPROVED_FILE));
	}

	@Test
	void swaggerUiOffersTheApprovedContractAndTheGeneratedDocument() throws Exception {
		MockHttpServletResponse config = get("/v3/api-docs/swagger-config");
		assertThat(config.getStatus()).isEqualTo(200);
		assertThat(config.getContentAsString()).contains("\"/api-contract/openapi.yaml\"", "\"/v3/api-docs\"",
				"Approved contract (openapi.yaml)", "Implemented so far (generated from code)");

		MockHttpServletResponse page = get("/swagger-ui/index.html");
		assertThat(page.getStatus()).isEqualTo(200);
		assertThat(page.getContentAsString()).containsIgnoringCase("swagger");
	}

	private MockHttpServletResponse get(String url) throws Exception {
		return this.mvc.perform(MockMvcRequestBuilders.get(url)).andReturn().getResponse();
	}

}
