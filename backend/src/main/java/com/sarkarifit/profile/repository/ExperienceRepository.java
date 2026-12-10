package com.sarkarifit.profile.repository;

import com.sarkarifit.profile.entity.ExperienceEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link ExperienceEntity}.
 */
public interface ExperienceRepository extends JpaRepository<ExperienceEntity, UUID> {

    Page<ExperienceEntity> findAllByUserIdOrderByStartDateDescIdAsc(UUID userId, Pageable pageable);

    long countByUserId(UUID userId);
}
