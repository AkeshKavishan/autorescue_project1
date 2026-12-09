package com.autorescue.contract;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;

import com.autorescue.common.config.OpenApiConfig;

/**
 * Compares the OpenAPI document springdoc generates from the code with the approved contract
 * docs/05-api/openapi.yaml (backlog M2-BE-04, decision D1: "code is a subset of the contract").
 *
 * For every endpoint the CODE implements:
 * - its path must start with /api/v1 (the contract's server URL);
 * - the same method and path must exist in the contract;
 * - parameters (where, name, required) must be the same, including parameters the contract
 *   declares once for a whole path, and parameters it defines by $ref in components;
 * - response status codes must be the same;
 * - whether it has a request body, and whether that body is required, must be the same;
 * - whether it needs a login or is public must be the same.
 * Contract operations not implemented yet are allowed (endpoints are built in M3-M10) and counted.
 * Comparing request/response schemas field by field is added when the first data classes exist (M3/M4).
 */
public final class ApiContract {

	/** The approved contract, read from the docs folder (tests run in backend/). */
	public static final Path APPROVED_FILE = Path.of("..", "docs", "05-api", "openapi.yaml");

	private ApiContract() {
	}

	/** One endpoint: method and path as written in the contract (without /api/v1). */
	public record Endpoint(String method, String path) implements Comparable<Endpoint> {

		@Override
		public int compareTo(Endpoint other) {
			return toString().compareTo(other.toString());
		}

		@Override
		public String toString() {
			return this.method + " " + this.path;
		}

	}

	public static OpenAPI readApproved() throws IOException {
		return Yaml31.mapper().readValue(Files.readString(APPROVED_FILE), OpenAPI.class);
	}

	public static OpenAPI readGenerated(String json) {
		return Json31.mapper().readValue(json, OpenAPI.class);
	}

	/** Every operation of a document, keyed by method and path (a prefix such as /api/v1 removed). */
	public static Map<Endpoint, Operation> operations(OpenAPI api, String prefixToRemove) {
		Map<Endpoint, Operation> result = new TreeMap<>();
		if (api.getPaths() == null) {
			return result;
		}
		api.getPaths().forEach((path, item) -> item.readOperationsMap()
			.forEach((method, operation) -> result.put(new Endpoint(method.name(), strip(path, prefixToRemove)),
					operation)));
		return result;
	}

	/** Contract operations that the code does not implement yet. */
	public static List<Endpoint> notYetImplemented(OpenAPI approved, OpenAPI generated) {
		Map<Endpoint, Operation> implemented = operations(generated, OpenApiConfig.API_BASE_PATH);
		return operations(approved, "").keySet().stream().filter((endpoint) -> !implemented.containsKey(endpoint)).toList();
	}

	/** Every way in which the implemented endpoints differ from the approved contract; empty = consistent. */
	public static List<String> differences(OpenAPI approved, OpenAPI generated) {
		List<String> problems = new ArrayList<>();
		if (generated.getPaths() == null) {
			return problems;
		}
		for (Map.Entry<String, PathItem> entry : generated.getPaths().entrySet()) {
			String fullPath = entry.getKey();
			for (Map.Entry<PathItem.HttpMethod, Operation> op : entry.getValue().readOperationsMap().entrySet()) {
				String method = op.getKey().name();
				if (!fullPath.startsWith(OpenApiConfig.API_BASE_PATH + "/")) {
					problems.add(method + " " + fullPath + ": not under " + OpenApiConfig.API_BASE_PATH);
					continue;
				}
				String path = strip(fullPath, OpenApiConfig.API_BASE_PATH);
				PathItem approvedItem = approved.getPaths().get(path);
				Operation approvedOp = (approvedItem != null) ? approvedItem.readOperationsMap().get(op.getKey()) : null;
				if (approvedOp == null) {
					problems.add(method + " " + fullPath + ": not in the approved contract");
					continue;
				}
				String name = method + " " + path;
				compare(problems, name, "parameters differ", parameters(approved, approvedItem, approvedOp),
						parameters(generated, entry.getValue(), op.getValue()));
				compare(problems, name, "response codes differ", responseCodes(approvedOp), responseCodes(op.getValue()));
				compare(problems, name, "request body differs", requestBody(approvedOp), requestBody(op.getValue()));
				compare(problems, name, "login requirement differs", login(approved, approvedOp), login(generated, op.getValue()));
			}
		}
		return problems;
	}

	private static void compare(List<String> problems, String endpoint, String what, Object approved, Object implemented) {
		if (!approved.equals(implemented)) {
			problems.add(endpoint + ": " + what + ": approved " + approved + ", implemented " + implemented);
		}
	}

	/** "in:name:required" for the path's and the operation's parameters, with $ref resolved. */
	private static TreeSet<String> parameters(OpenAPI api, PathItem item, Operation operation) {
		TreeSet<String> result = new TreeSet<>();
		List<Parameter> all = new ArrayList<>();
		if (item.getParameters() != null) {
			all.addAll(item.getParameters());
		}
		if (operation.getParameters() != null) {
			all.addAll(operation.getParameters());
		}
		for (Parameter parameter : all) {
			Parameter resolved = resolve(api, parameter);
			result.add(resolved.getIn() + ":" + resolved.getName() + ":" + Boolean.TRUE.equals(resolved.getRequired()));
		}
		return result;
	}

	private static Parameter resolve(OpenAPI api, Parameter parameter) {
		String ref = parameter.get$ref();
		if (ref == null) {
			return parameter;
		}
		String key = ref.substring(ref.lastIndexOf('/') + 1);
		Parameter target = (api.getComponents() != null && api.getComponents().getParameters() != null)
				? api.getComponents().getParameters().get(key) : null;
		if (target == null) {
			throw new IllegalStateException("Parameter reference " + ref + " cannot be resolved");
		}
		return target;
	}

	private static TreeSet<String> responseCodes(Operation operation) {
		return (operation.getResponses() != null) ? new TreeSet<>(operation.getResponses().keySet()) : new TreeSet<>();
	}

	/** "none", "required" or "optional" (OpenAPI: a body without required: true is optional). */
	private static String requestBody(Operation operation) {
		if (operation.getRequestBody() == null) {
			return "none";
		}
		return Boolean.TRUE.equals(operation.getRequestBody().getRequired()) ? "required" : "optional";
	}

	/** "public" if the operation needs no login, otherwise "login required" (inherits the global security). */
	private static String login(OpenAPI api, Operation operation) {
		List<SecurityRequirement> security = (operation.getSecurity() != null) ? operation.getSecurity() : api.getSecurity();
		boolean isPublic = security == null || security.isEmpty() || security.stream().anyMatch(Map::isEmpty);
		return isPublic ? "public" : "login required";
	}

	private static String strip(String path, String prefix) {
		return (!prefix.isEmpty() && path.startsWith(prefix + "/")) ? path.substring(prefix.length()) : path;
	}

}
