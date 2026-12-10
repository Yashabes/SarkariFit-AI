package com.sarkarifit.recruitment.repository;

import com.sarkarifit.recruitment.entity.JobPost;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobPostRepository extends JpaRepository<JobPost, UUID>, JpaSpecificationExecutor<JobPost> {
    boolean existsByRecruitmentId(UUID recruitmentId);

    @Query("select p.recruitment.id from JobPost p where p.id = :id")
    Optional<UUID> findRecruitmentId(@Param("id") UUID id);

    @Override
    @EntityGraph(attributePaths = {"recruitment", "recruitment.organization"})
    Page<JobPost> findAll(Specification<JobPost> specification, Pageable pageable);

    @EntityGraph(attributePaths = {"recruitment", "recruitment.organization"})
    Optional<JobPost> findByIdAndRecruitmentPublishedAtIsNotNull(UUID id);
}
