package com.autorescue.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * API documentation (backlog M2-BE-04, architecture ADR-12: "OpenAPI generated from code").
 *
 * springdoc builds the OpenAPI document from the controllers at /v3/api-docs. This class gives that
 * generated document the same title, version and login scheme as the approved contract
 * (docs/05-api/openapi.yaml), so the two can be compared by ApiContractTest.
 *
 * Everything here is visible only when the documentation is switched on (dev profile, see
 * application.yml and application-dev.yml); by default, and so in production, it is off,
 * including the Swagger UI's own files.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

	/** Base path of every mobile API endpoint (docs/05-api/README.md section 1). */
	public static final String API_BASE_PATH = "/api/v1";

	/** Version of the approved contract; ApiDocumentationTest checks it equals openapi.yaml info.version. */
	static final String CONTRACT_VERSION = "1.2.0";

	/** Name of the login scheme in the approved contract (components.securitySchemes). */
	static final String BEARER_AUTH = "bearerAuth";

	@Bean
	OpenAPI autoRescueOpenApi() {
		return new OpenAPI()
			.info(new Info().title("AutoRescue API")
				.version(CONTRACT_VERSION)
				.summary("Implemented part of the AutoRescue API, generated from the code. "
						+ "The full approved contract is docs/05-api/openapi.yaml."))
			.components(new Components().addSecuritySchemes(BEARER_AUTH,
					new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
			// As in the contract: every operation needs a login unless it declares itself public.
			.addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
	}

	/**
	 * Serves the approved contract, unchanged, at /api-contract/openapi.yaml for the Swagger UI.
	 * The file is packaged from docs/05-api/openapi.yaml by the build (pom.xml), never copied by hand.
	 * Registered only when the Swagger UI is switched on.
	 */
	@Configuration(proxyBeanMethods = false)
	@ConditionalOnBooleanProperty("springdoc.swagger-ui.enabled")
	static class ApprovedContractResource implements WebMvcConfigurer {

		@Override
		public void addResourceHandlers(ResourceHandlerRegistry registry) {
			// The build puts only openapi.yaml in classpath:api-contract/ (pom.xml), so nothing else is exposed.
			registry.addResourceHandler("/api-contract/**").addResourceLocations("classpath:/api-contract/");
		}

	}

	/**
	 * When the Swagger UI is switched off (the default, so also production), its files must not be
	 * reachable either. Spring Boot serves every library's web files under /webjars/**, which would
	 * still show the stock Swagger UI app (with a public demo document). This more specific mapping
	 * has no file locations, so every /webjars/swagger-ui/... address answers 404 instead.
	 */
	@Configuration(proxyBeanMethods = false)
	@ConditionalOnBooleanProperty(name = "springdoc.swagger-ui.enabled", havingValue = false, matchIfMissing = true)
	static class SwaggerUiFilesHidden implements WebMvcConfigurer {

		@Override
		public void addResourceHandlers(ResourceHandlerRegistry registry) {
			registry.addResourceHandler("/webjars/swagger-ui/**");
		}

	}

}
