package com.autorescue.contract;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.autorescue.common.config.DocsSwitchedOn;
import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Backlog M2-BE-04: "contract test that the running API matches openapi.yaml v1.2".
 *
 * Starts the real application, reads the OpenAPI document springdoc generates from its controllers,
 * and compares every implemented endpoint with the approved contract (see ApiContract). Endpoints
 * of the contract that are not built yet are allowed and counted. ApiContractSelfTest proves the
 * comparison catches wrong endpoints, so this test cannot pass just because few endpoints exist.
 */
@SpringBootTest(properties = { DocsSwitchedOn.API_DOCS, DocsSwitchedOn.SWAGGER_UI })
@Import(PostgisTestcontainersConfiguration.class)
class ApiContractTest {

	/** Operations in the approved contract v1.2 (docs/05-api/README.md section 7c: 45 paths, 52 operations). */
	private static final int APPROVED_OPERATIONS = 52;

	@Autowired
	private WebApplicationContext context;

	@Test
	void everyImplementedEndpointMatchesTheApprovedContract() throws Exception {
		OpenAPI approved = ApiContract.readApproved();
		OpenAPI generated = generated();

		assertThat(ApiContract.differences(approved, generated))
			.as("implemented endpoints that differ from docs/05-api/openapi.yaml")
			.isEmpty();
	}

	@Test
	void allContractOperationsAreEitherImplementedOrStillToBuild() throws Exception {
		OpenAPI approved = ApiContract.readApproved();
		OpenAPI generated = generated();

		// The approved contract is read completely (a guard against a parser silently losing operations)
		assertThat(ApiContract.operations(approved, "")).hasSize(APPROVED_OPERATIONS);
		int implemented = ApiContract.operations(generated, "/api/v1").size();
		assertThat(implemented + ApiContract.notYetImplemented(approved, generated).size())
			.as("implemented + still to build = all contract operations (no extra endpoints)")
			.isEqualTo(APPROVED_OPERATIONS);
	}

	/**
	 * The document springdoc generates. It must really be there: if /v3/api-docs failed, an empty
	 * answer would look like "no endpoints implemented" and the comparison would pass without checking.
	 */
	private OpenAPI generated() throws Exception {
		MockHttpServletResponse response = MockMvcBuilders.webAppContextSetup(this.context)
			.build()
			.perform(MockMvcRequestBuilders.get("/v3/api-docs"))
			.andReturn()
			.getResponse();
		assertThat(response.getStatus()).as("GET /v3/api-docs status").isEqualTo(200);
		OpenAPI generated = ApiContract.readGenerated(response.getContentAsString());
		assertThat(generated).as("generated OpenAPI document").isNotNull();
		assertThat(generated.getOpenapi()).as("generated document's openapi version").isNotBlank();
		return generated;
	}

}
