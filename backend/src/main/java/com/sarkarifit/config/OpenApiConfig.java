package com.sarkarifit.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures OpenAPI 3 specification metadata for SarkariFit AI REST endpoints.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI sarkariFitOpenApi(AppProperties appProperties) {
        return new OpenAPI()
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
