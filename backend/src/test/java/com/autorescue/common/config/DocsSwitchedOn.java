package com.autorescue.common.config;

/**
 * The two switches that turn the API documentation on, as application-dev.yml does. Tests that use
 * exactly these properties share one Spring context (and one temporary database).
 */
public final class DocsSwitchedOn {

	public static final String API_DOCS = "springdoc.api-docs.enabled=true";

	public static final String SWAGGER_UI = "springdoc.swagger-ui.enabled=true";

	private DocsSwitchedOn() {
	}

}
