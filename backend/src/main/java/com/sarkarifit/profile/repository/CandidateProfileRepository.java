package com.sarkarifit.profile.repository;

import com.sarkarifit.profile.entity.CandidateProfileEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link CandidateProfileEntity}.
 */
public interface CandidateProfileRepository extends JpaRepository<CandidateProfileEntity, UUID> {

    Optional<CandidateProfileEntity> findByUserId(UUID userId);
}
