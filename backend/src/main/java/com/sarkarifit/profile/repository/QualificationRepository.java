package com.sarkarifit.profile.repository;

import com.sarkarifit.profile.entity.QualificationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link QualificationEntity}.
 */
public interface QualificationRepository extends JpaRepository<QualificationEntity, UUID> {

    Page<QualificationEntity> findAllByUserIdOrderByCreatedAtDescIdAsc(UUID userId, Pageable pageable);

    long countByUserId(UUID userId);
}
