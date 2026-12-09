package com.sarkarifit;

import static org.assertj.core.api.Assertions.assertThat;

import com.sarkarifit.common.entity.SystemMetadataEntity;
import com.sarkarifit.common.repository.SystemMetadataRepository;
import com.sarkarifit.support.AbstractPostgresIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class FlywayMigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SystemMetadataRepository systemMetadataRepository;

    @Test
    void cleanDatabaseMigratesWithPgvectorAndBaselineMetadata() {
        List<String> extensions = jdbcTemplate.queryForList(
                "SELECT extname FROM pg_extension WHERE extname IN ('vector', 'pgcrypto')",
                String.class);

        assertThat(extensions).containsExactlyInAnyOrder("vector", "pgcrypto");

        SystemMetadataEntity baselineVersion = systemMetadataRepository
                .findByMetaKey("schema.baseline.version")
                .orElseThrow();
        assertThat(baselineVersion.getMetaValue()).isEqualTo("0.1.0");

        SystemMetadataEntity affiliation = systemMetadataRepository
                .findByMetaKey("platform.affiliation")
                .orElseThrow();
        assertThat(affiliation.getMetaValue()).isEqualTo("independent-non-government-advisory");
    }
}
