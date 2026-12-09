package com.sarkarifit.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures OpenAPI 3 specification metadata and JWT bearer authentication documentation.
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI sarkariFitOpenApi(AppProperties appProperties) {
        return new OpenAPI()
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Short-lived JWT access token")))
                .info(new Info()
                        .title("SarkariFit AI API")
                        .version(appProperties.version())
                        .description(
                                "REST API for SarkariFit AI — an independent government recruitment "
                                + "intelligence and eligibility advisory platform. "
                                + appProperties.disclaimer())
                        .contact(new Contact().name("SarkariFit AI Engineering")));
    }
}
