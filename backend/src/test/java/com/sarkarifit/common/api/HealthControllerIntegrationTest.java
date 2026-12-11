package com.sarkarifit.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.common.web.CorrelationIdFilter;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HealthControllerIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void apiHealthEndpointReturnsUpWithDatabaseAndCorrelationHeader() {
        ResponseEntity<HealthResponse> response = restTemplate.getForEntity("/api/v1/health", HealthResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst(CorrelationIdFilter.REQUEST_ID_HEADER)).isNotBlank();
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo("UP");
        assertThat(response.getBody().database()).isEqualTo("UP");
        assertThat(response.getBody().service()).isEqualTo("sarkarifit-backend");
        assertThat(response.getBody().version()).isEqualTo("0.14.0");
        assertThat(response.getBody().timestamp()).isNotNull();
        assertThat(response.getBody().disclaimer()).contains("independent advisory platform");
    }

    @Test
    void actuatorHealthProbesAreUpAndSensitiveEndpointsAreNotExposed() {
        ParameterizedTypeReference<Map<String, Object>> mapType = new ParameterizedTypeReference<>() {};

        ResponseEntity<Map<String, Object>> health =
                restTemplate.exchange("/actuator/health", HttpMethod.GET, null, mapType);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).containsEntry("status", "UP");
        assertThat(health.getBody()).doesNotContainKey("components");

        ResponseEntity<Map<String, Object>> readiness =
                restTemplate.exchange("/actuator/health/readiness", HttpMethod.GET, null, mapType);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readiness.getBody()).containsEntry("status", "UP");

        ResponseEntity<Map<String, Object>> liveness =
                restTemplate.exchange("/actuator/health/liveness", HttpMethod.GET, null, mapType);
        assertThat(liveness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(liveness.getBody()).containsEntry("status", "UP");

        ResponseEntity<String> envEndpoint = restTemplate.getForEntity("/actuator/env", String.class);
        assertThat(envEndpoint.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void openApiDocsEndpointIsAccessible() {
        ResponseEntity<String> docs = restTemplate.getForEntity("/v3/api-docs", String.class);

        assertThat(docs.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(docs.getBody()).contains("/api/v1/health");
        assertThat(docs.getBody()).contains("SarkariFit AI API");
    }
}
