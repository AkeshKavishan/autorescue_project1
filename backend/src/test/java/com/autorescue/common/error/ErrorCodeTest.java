package com.autorescue.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.springframework.http.HttpStatus;

/**
 * Checks the 31 error codes against the approved API specification
 * (docs/05-api/openapi.yaml and docs/05-api/README.md section 2). Backlog M2-BE-03.
 */
class ErrorCodeTest {

	private static final Path OPENAPI = Path.of("..", "docs", "05-api", "openapi.yaml");

	/** HTTP status of every code, copied from the table in docs/05-api/README.md section 2. */
	private static final Map<String, Integer> DOCUMENTED_STATUS = Map.ofEntries(
			Map.entry("VALIDATION_ERROR", 400), Map.entry("MALFORMED_REQUEST", 400),
			Map.entry("UNAUTHENTICATED", 401), Map.entry("INVALID_CREDENTIALS", 401),
			Map.entry("TOKEN_EXPIRED", 401), Map.entry("TOKEN_INVALID", 401), Map.entry("SESSION_REVOKED", 401),
			Map.entry("ACCOUNT_DISABLED", 403), Map.entry("FORBIDDEN", 403), Map.entry("NOT_FOUND", 404),
			Map.entry("RATE_LIMITED", 429), Map.entry("EMAIL_ALREADY_REGISTERED", 409),
			Map.entry("RESET_TOKEN_INVALID", 400), Map.entry("ACTIVE_JOBS_EXIST", 409),
			Map.entry("VEHICLE_IN_ACTIVE_REQUEST", 409), Map.entry("PROVIDER_PROFILE_EXISTS", 409),
			Map.entry("PROFILE_INCOMPLETE", 422), Map.entry("CAPACITY_BELOW_ACTIVE_JOBS", 409),
			Map.entry("FILE_TOO_LARGE", 400), Map.entry("UNSUPPORTED_FILE_TYPE", 400),
			Map.entry("ACTIVE_REQUEST_EXISTS", 409), Map.entry("PROVIDER_NOT_ELIGIBLE", 422),
			Map.entry("PROVIDER_NOT_ACCEPTING", 422), Map.entry("PROVIDER_AT_CAPACITY", 409),
			Map.entry("OFFER_NO_LONGER_AVAILABLE", 409), Map.entry("ILLEGAL_TRANSITION", 409),
			Map.entry("STALE_VERSION", 409), Map.entry("CANCEL_NOT_ALLOWED", 409), Map.entry("ALREADY_REVIEWED", 409),
			Map.entry("REVIEW_NOT_ALLOWED", 422), Map.entry("INTERNAL_ERROR", 500));

	@Test
	void theCodesAreExactlyTheOnesInTheApiSpecificationInTheSameOrder() throws IOException {
		List<String> inJava = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();
		assertThat(inJava).hasSize(31).containsExactlyElementsOf(codesInOpenApi());
	}

	@ParameterizedTest(name = "{0}")
	@EnumSource(ErrorCode.class)
	void eachCodeHasItsDocumentedStatusTitleAndType(ErrorCode code) {
		assertThat(code.defaultStatus().value()).as("status of %s", code).isEqualTo(DOCUMENTED_STATUS.get(code.name()));
		assertThat(code.title()).as("title of %s", code).isNotBlank();
		assertThat(code.type()).as("type of %s", code)
			.isEqualTo(URI.create(ErrorCode.TYPE_BASE + code.name().toLowerCase(Locale.ROOT).replace('_', '-')));
		assertThat(code.allows(code.defaultStatus())).isTrue();
	}

	@Test
	void theTypeLinkMatchesTheExampleInTheSpecification() {
		assertThat(ErrorCode.OFFER_NO_LONGER_AVAILABLE.type())
			.hasToString("https://autorescue.app/problems/offer-no-longer-available");
	}

	@Test
	void providerAtCapacityMayAlsoBe422ButNothingElse() {
		assertThat(ErrorCode.PROVIDER_AT_CAPACITY.allows(HttpStatus.valueOf(422))).isTrue();
		assertThat(new ApiException(ErrorCode.PROVIDER_AT_CAPACITY, HttpStatus.valueOf(422), "full").getStatus().value())
			.isEqualTo(422);
		assertThat(new ApiException(ErrorCode.PROVIDER_AT_CAPACITY, "full").getStatus().value()).isEqualTo(409);
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new ApiException(ErrorCode.PROVIDER_AT_CAPACITY, HttpStatus.BAD_REQUEST, "x"));
	}

	@Test
	void noOtherCodeAcceptsAnUndocumentedStatus() {
		for (ErrorCode code : ErrorCode.values()) {
			if (code == ErrorCode.PROVIDER_AT_CAPACITY) {
				continue;
			}
			for (HttpStatus status : List.of(HttpStatus.BAD_REQUEST, HttpStatus.CONFLICT, HttpStatus.valueOf(422),
					HttpStatus.INTERNAL_SERVER_ERROR)) {
				assertThat(code.allows(status)).as("%s with %s", code, status.value())
					.isEqualTo(status.equals(code.defaultStatus()));
			}
		}
	}

	/** Reads the ErrorCode enum list from docs/05-api/openapi.yaml. */
	private static List<String> codesInOpenApi() throws IOException {
		List<String> codes = new ArrayList<>();
		boolean inErrorCode = false;
		boolean inEnum = false;
		for (String line : Files.readAllLines(OPENAPI)) {
			if (line.equals("    ErrorCode:")) {
				inErrorCode = true;
				continue;
			}
			if (inErrorCode && line.trim().equals("enum:")) {
				inEnum = true;
				continue;
			}
			if (inEnum) {
				String trimmed = line.trim();
				if (!trimmed.startsWith("- ")) {
					break;
				}
				codes.add(trimmed.substring(2).trim());
			}
		}
		return codes;
	}

}
