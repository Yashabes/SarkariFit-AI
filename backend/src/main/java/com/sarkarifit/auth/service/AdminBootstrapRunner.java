package com.sarkarifit.auth.service;

import com.sarkarifit.config.AppProperties;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Controlled one-time admin bootstrapper. Disabled by default and never ships a default password.
 */
@Component
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);
    private static final int MIN_ADMIN_PASSWORD_LENGTH = 12;

    private final AppProperties appProperties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AdminBootstrapRunner(
            AppProperties appProperties,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            Clock clock) {
        this.appProperties = appProperties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        AppProperties.Security.Bootstrap.Admin config = appProperties.security().bootstrap().admin();
        if (!config.enabled()) {
            return;
        }

        if (config.email() == null || config.email().isBlank()
                || config.password() == null || config.password().isBlank()) {
            throw new IllegalStateException(
                    "Admin bootstrap is enabled, but ADMIN_BOOTSTRAP_EMAIL or ADMIN_BOOTSTRAP_PASSWORD is missing.");
        }
        if (config.password().length() < MIN_ADMIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "Admin bootstrap password must be at least 12 characters.");
        }

        String normalizedEmail = UserEntity.normalizeEmail(config.email());
        if (userRepository.existsByEmailNormalized(normalizedEmail)) {
            return;
        }

        UserEntity admin = UserEntity.create(
                config.email(),
                passwordEncoder.encode(config.password()),
                "Platform Administrator",
                Role.ADMIN,
                true,
                Instant.now(clock));
        UserEntity saved = userRepository.save(admin);
        log.info("Bootstrapped initial ADMIN account userId={}", saved.getId());
    }
}
