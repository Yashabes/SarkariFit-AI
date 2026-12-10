package com.sarkarifit.profile.repository;

import com.sarkarifit.profile.entity.JobPreferenceEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link JobPreferenceEntity}.
 */
public interface JobPreferenceRepository extends JpaRepository<JobPreferenceEntity, UUID> {

    @EntityGraph(attributePaths = {"preferredOrganizations", "preferredCategories", "preferredLocations"})
    Optional<JobPreferenceEntity> findByUserId(UUID userId);
}
