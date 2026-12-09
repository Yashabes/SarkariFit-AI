package com.sarkarifit.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents baseline system metadata persisted in {@code system_metadata}.
 */
@Entity
@Table(name = "system_metadata")
public class SystemMetadataEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "meta_key", nullable = false, unique = true, length = 100)
    private String metaKey;

    @Column(name = "meta_value", nullable = false, length = 500)
    private String metaValue;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SystemMetadataEntity() {
        // JPA requirement
    }

    public UUID getId() {
        return id;
    }

    public String getMetaKey() {
        return metaKey;
    }

    public String getMetaValue() {
        return metaValue;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
