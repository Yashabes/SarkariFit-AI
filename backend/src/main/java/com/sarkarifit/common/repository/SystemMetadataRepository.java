package com.sarkarifit.common.repository;

import com.sarkarifit.common.entity.SystemMetadataEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for reading baseline {@link SystemMetadataEntity} entries.
 */
public interface SystemMetadataRepository extends JpaRepository<SystemMetadataEntity, UUID> {

    Optional<SystemMetadataEntity> findByMetaKey(String metaKey);
}
