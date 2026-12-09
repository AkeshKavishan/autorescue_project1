package contractfixtures;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * TEST-ONLY endpoints for ApiContractSelfTest. This package is outside com.autorescue, so the
 * application never scans it: only the self-test imports this controller.
 *
 * Two endpoints copy the approved contract exactly; the others each break it in one known way.
 */
@RestController
public class FakeApiController {

	/** Matches the contract: public, responses 200 and 429, no parameters. */
	@GetMapping("/api/v1/vehicle-categories")
	@SecurityRequirements
	@ApiResponses({ @ApiResponse(responseCode = "200", description = "List"),
			@ApiResponse(responseCode = "429", description = "Rate limited") })
	public List<String> vehicleCategories() {
		return List.of();
	}

	/** Matches the contract, whose vehicleId parameter is declared once for the path, by $ref. */
	@GetMapping("/api/v1/vehicles/{vehicleId}")
	@ApiResponses({ @ApiResponse(responseCode = "200", description = "Vehicle"),
			@ApiResponse(responseCode = "401", description = "Unauthenticated"),
			@ApiResponse(responseCode = "403", description = "Forbidden"),
			@ApiResponse(responseCode = "404", description = "Not found") })
	public String vehicle(@PathVariable UUID vehicleId) {
		return "";
	}

	/** WRONG: a path the contract does not have. */
	@GetMapping("/api/v1/vehicle-categoriez")
	@SecurityRequirements
	@ApiResponses(@ApiResponse(responseCode = "200", description = "List"))
	public List<String> misspelledPath() {
		return List.of();
	}

	/** WRONG: an extra required parameter, and the 429 response is missing. */
	@GetMapping("/api/v1/fuel-types")
	@SecurityRequirements
	@ApiResponses(@ApiResponse(responseCode = "200", description = "List"))
	public List<String> fuelTypes(@RequestParam String lang) {
		return List.of();
	}

	/** WRONG: public, but the contract requires a login for the customer's vehicle list. */
	@GetMapping("/api/v1/vehicles")
	@SecurityRequirements
	@ApiResponses({ @ApiResponse(responseCode = "200", description = "List"),
			@ApiResponse(responseCode = "401", description = "Unauthenticated"),
			@ApiResponse(responseCode = "403", description = "Forbidden") })
	public List<String> vehicles() {
		return List.of();
	}

	/** WRONG: the path exists in the contract, but only with GET. */
	@PostMapping("/api/v1/vehicle-categories")
	@SecurityRequirements
	@ApiResponses({ @ApiResponse(responseCode = "200", description = "List"),
			@ApiResponse(responseCode = "429", description = "Rate limited") })
	public List<String> createVehicleCategory() {
		return List.of();
	}

	/** WRONG: the request body is optional, but the contract requires it (same login and responses). */
	@PutMapping("/api/v1/users/me")
	@ApiResponses({ @ApiResponse(responseCode = "200", description = "Profile"),
			@ApiResponse(responseCode = "400", description = "Invalid"),
			@ApiResponse(responseCode = "401", description = "Unauthenticated") })
	public String updateProfile(@RequestBody(required = false) String profile) {
		return "";
	}

	/** WRONG: outside /api/v1. */
	@GetMapping("/hello")
	@SecurityRequirements
	@ApiResponses(@ApiResponse(responseCode = "200", description = "Hello"))
	public String hello() {
		return "hello";
	}

}
