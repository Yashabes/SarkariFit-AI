package com.sarkarifit.auth.repository;

import com.sarkarifit.auth.entity.EmailVerificationTokenEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link EmailVerificationTokenEntity}.
 */
public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationTokenEntity, UUID> {

    @Query("SELECT t FROM EmailVerificationTokenEntity t JOIN FETCH t.user WHERE t.tokenHash = :tokenHash")
    Optional<EmailVerificationTokenEntity> findByTokenHashWithUser(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("UPDATE EmailVerificationTokenEntity t SET t.usedAt = :now "
            + "WHERE t.user.id = :userId AND t.usedAt IS NULL")
    int invalidateAllUnusedByUserId(@Param("userId") UUID userId, @Param("now") Instant now);
}
