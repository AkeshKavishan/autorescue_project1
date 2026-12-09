package com.autorescue.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.common.config.DocsSwitchedOn;
import com.autorescue.support.PostgisTestcontainersConfiguration;

import contractfixtures.FakeApiController;

/**
 * Proves the contract comparison is meaningful (M2-BE-04, decision D1). The application is started
 * with FakeApiController, whose endpoints copy the contract exactly or break it in one known way each,
 * and the real springdoc document is compared with the real openapi.yaml.
 */
@SpringBootTest(properties = { DocsSwitchedOn.API_DOCS, DocsSwitchedOn.SWAGGER_UI })
@Import({ PostgisTestcontainersConfiguration.class, FakeApiController.class })
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ApiContractSelfTest {

	@Autowired
	private WebApplicationContext context;

	private OpenAPI approved;

	private List<String> differences;

	@BeforeAll
	void compareFakeEndpointsWithTheContract() throws Exception {
		MockHttpServletResponse response = MockMvcBuilders.webAppContextSetup(this.context)
			.build()
			.perform(MockMvcRequestBuilders.get("/v3/api-docs"))
			.andReturn()
			.getResponse();
		assertThat(response.getStatus()).as("GET /v3/api-docs status").isEqualTo(200);
		this.approved = ApiContract.readApproved();
		OpenAPI generated = ApiContract.readGenerated(response.getContentAsString());
		assertThat(generated.getOpenapi()).as("generated document's openapi version").isNotBlank();
		this.differences = ApiContract.differences(this.approved, generated);
	}

	@Test
	void endpointsThatCopyTheContractExactlyAreAccepted() {
		assertThat(this.differences).noneMatch((line) -> line.startsWith("GET /vehicle-categories:"))
			.noneMatch((line) -> line.startsWith("GET /vehicles/{vehicleId}:"));
	}

	@Test
	void aPathTheContractDoesNotHaveIsReported() {
		assertThat(this.differences).contains("GET /api/v1/vehicle-categoriez: not in the approved contract");
	}

	@Test
	void anExtraParameterAndAMissingResponseAreReported() {
		assertThat(this.differences).contains(
				"GET /fuel-types: parameters differ: approved [], implemented [query:lang:true]",
				"GET /fuel-types: response codes differ: approved [200, 429], implemented [200]");
	}

	@Test
	void aPublicEndpointThatShouldNeedALoginIsReported() {
		assertThat(this.differences)
			.contains("GET /vehicles: login requirement differs: approved login required, implemented public");
	}

	@Test
	void aWrongHttpMethodOnAnExistingPathIsReported() {
		assertThat(this.differences).contains("POST /api/v1/vehicle-categories: not in the approved contract");
	}

	@Test
	void anOptionalBodyWhereTheContractRequiresOneIsReported() {
		assertThat(this.differences)
			.contains("PUT /users/me: request body differs: approved required, implemented optional");
	}

	@Test
	void anEndpointOutsideTheApiBasePathIsReported() {
		assertThat(this.differences).contains("GET /hello: not under /api/v1");
	}

	@Test
	void nothingElseIsReported() {
		assertThat(this.differences).hasSize(7);
	}

}
