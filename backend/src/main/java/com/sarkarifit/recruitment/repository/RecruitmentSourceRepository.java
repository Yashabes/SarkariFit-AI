package com.sarkarifit.recruitment.repository;

import com.sarkarifit.recruitment.entity.RecruitmentSource;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecruitmentSourceRepository extends JpaRepository<RecruitmentSource, UUID> {
}
