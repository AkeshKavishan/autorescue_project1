package com.autorescue.common.error;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sends fake HTTP requests to a small test-only controller and checks the exact error
 * answers against docs/05-api/README.md section 2 (backlog M2-BE-03).
 */
class ApiExceptionHandlerTest {

	private static final String ACTIVE_ID = "3f2b8c1e-4a5d-4e6f-8a9b-0c1d2e3f4a5b";

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.mvc = MockMvcBuilders.standaloneSetup(new ErrorTestController())
			.setControllerAdvice(new ApiExceptionHandler())
			.build();
	}

	@Test
	void businessErrorHasTheApprovedShape() throws Exception {
		this.mvc.perform(get("/api/v1/test/offer-gone"))
			.andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.type").value("https://autorescue.app/problems/offer-no-longer-available"))
			.andExpect(jsonPath("$.title").value("This request is no longer available"))
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.code").value("OFFER_NO_LONGER_AVAILABLE"))
			.andExpect(jsonPath("$.detail").value("The offer timed out at 05:32:00 UTC."))
			.andExpect(jsonPath("$.instance").value("/api/v1/test/offer-gone"))
			.andExpect(jsonPath("$.traceId", matchesPattern("[0-9a-f]{10}")));
	}

	@Test
	void providerAtCapacityIs422WhenTheCustomerPicksAFullProvider() throws Exception {
		this.mvc.perform(get("/api/v1/test/capacity-customer"))
			.andExpect(status().is(422))
			.andExpect(jsonPath("$.status").value(422))
			.andExpect(jsonPath("$.code").value("PROVIDER_AT_CAPACITY"));
	}

	@Test
	void providerAtCapacityIs409ByDefault() throws Exception {
		this.mvc.perform(get("/api/v1/test/capacity-provider"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("PROVIDER_AT_CAPACITY"));
	}

	@Test
	void activeRequestExistsIncludesTheActiveRequestId() throws Exception {
		this.mvc.perform(get("/api/v1/test/active-request"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ACTIVE_REQUEST_EXISTS"))
			.andExpect(jsonPath("$.activeRequestId").value(ACTIVE_ID));
	}

	@Test
	void staleVersionIncludesTheCurrentStatusAndVersion() throws Exception {
		this.mvc.perform(get("/api/v1/test/stale"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("STALE_VERSION"))
			.andExpect(jsonPath("$.currentStatus").value("ON_THE_WAY"))
			.andExpect(jsonPath("$.currentVersion").value(4));
	}

	@Test
	void rateLimitedSendsRetryAfter() throws Exception {
		this.mvc.perform(get("/api/v1/test/rate"))
			.andExpect(status().isTooManyRequests())
			.andExpect(header().string("Retry-After", "30"))
			.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
	}

	@Test
	void invalidBodyFieldIsAValidationErrorListingTheField() throws Exception {
		this.mvc.perform(post("/api/v1/test/vehicles").contentType(MediaType.APPLICATION_JSON)
			.content("{\"manufactureYear\": 1900}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.errors[0].field").value("manufactureYear"))
			.andExpect(jsonPath("$.errors[0].message").isNotEmpty());
	}

	@Test
	void invalidRequestParameterIsAValidationError() throws Exception {
		this.mvc.perform(get("/api/v1/test/search").param("size", "500"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.errors[0].field").value("size"));
	}

	@Test
	void invalidPathVariableIsAValidationError() throws Exception {
		// method validation: a constraint on a @PathVariable
		this.mvc.perform(get("/api/v1/test/requests/0"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.errors[0].field").value("id"))
			.andExpect(jsonPath("$.errors[0].message").isNotEmpty());
	}

	@Test
	void invalidBodyAndParameterTogetherListEveryField() throws Exception {
		// method validation of a whole method: the @Valid body is reported as object field errors
		// (ParameterErrors) and the parameter as a simple value, in one VALIDATION_ERROR answer
		this.mvc.perform(post("/api/v1/test/vehicles/check").param("size", "500")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"manufactureYear\": 1900}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.detail").value("One or more fields are invalid."))
			.andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("manufactureYear", "size")));
	}

	@Test
	void missingRequiredParameterIsAValidationError() throws Exception {
		this.mvc.perform(get("/api/v1/test/required"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.errors[0].field").value("q"));
	}

	@Test
	void brokenJsonIsMalformed() throws Exception {
		this.mvc.perform(post("/api/v1/test/vehicles").contentType(MediaType.APPLICATION_JSON)
			.content("{\"manufactureYear\": "))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
	}

	@Test
	void wrongValueTypeIsMalformed() throws Exception {
		this.mvc.perform(get("/api/v1/test/items/abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
	}

	@Test
	void unknownPathIsNotFound() throws Exception {
		this.mvc.perform(get("/api/v1/does-not-exist"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void unsupportedMethodIsNotFound() throws Exception {
		this.mvc.perform(delete("/api/v1/test/offer-gone"))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void unexpectedErrorIs500WithoutLeakingDetails() throws Exception {
		this.mvc.perform(get("/api/v1/test/boom"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
			.andExpect(jsonPath("$.traceId", matchesPattern("[0-9a-f]{10}")))
			.andExpect(content().string(not(containsString("hunter2"))))
			.andExpect(content().string(not(containsString("10.0.0.5"))))
			.andExpect(content().string(not(containsString("IllegalStateException"))))
			.andExpect(content().string(not(containsString("at com.autorescue"))));
	}

	/** Test-only controller: each endpoint triggers one kind of error. Never part of the application. */
	@RestController
	@RequestMapping("/api/v1/test")
	static class ErrorTestController {

		record VehicleBody(@NotNull @Min(1950) @Max(2027) Integer manufactureYear) {
		}

		@GetMapping("/offer-gone")
		void offerGone() {
			throw new ApiException(ErrorCode.OFFER_NO_LONGER_AVAILABLE, "The offer timed out at 05:32:00 UTC.");
		}

		@GetMapping("/capacity-customer")
		void capacityCustomer() {
			throw new ApiException(ErrorCode.PROVIDER_AT_CAPACITY, HttpStatus.valueOf(422), "Pick another provider.");
		}

		@GetMapping("/capacity-provider")
		void capacityProvider() {
			throw new ApiException(ErrorCode.PROVIDER_AT_CAPACITY, "You are at full capacity.");
		}

		@GetMapping("/active-request")
		void activeRequest() {
			throw new ApiException(ErrorCode.ACTIVE_REQUEST_EXISTS, "You already have an active request.")
				.withActiveRequestId(UUID.fromString(ACTIVE_ID));
		}

		@GetMapping("/stale")
		void stale() {
			throw new ApiException(ErrorCode.STALE_VERSION, "The job was changed first.").withCurrentStatus("ON_THE_WAY")
				.withCurrentVersion(4);
		}

		@GetMapping("/rate")
		void rate() {
			throw new ApiException(ErrorCode.RATE_LIMITED, "Too many requests.").withRetryAfter(Duration.ofSeconds(30));
		}

		@PostMapping("/vehicles")
		void createVehicle(@Valid @RequestBody VehicleBody body) {
		}

		@GetMapping("/search")
		void search(@RequestParam @Min(1) @Max(100) int size) {
		}

		@PostMapping("/vehicles/check")
		void checkVehicle(@Valid @RequestBody VehicleBody body, @RequestParam @Max(100) int size) {
		}

		@GetMapping("/requests/{id}")
		void request(@PathVariable @Min(1) Long id) {
		}

		@GetMapping("/required")
		void required(@RequestParam String q) {
		}

		@GetMapping("/items/{id}")
		void item(@PathVariable Long id) {
		}

		@GetMapping("/boom")
		void boom() {
			throw new IllegalStateException("database password=hunter2 at host 10.0.0.5");
		}

	}

}
