package com.sarkarifit.recruitment.repository;

import com.sarkarifit.recruitment.entity.Organization;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, UUID> {
}
