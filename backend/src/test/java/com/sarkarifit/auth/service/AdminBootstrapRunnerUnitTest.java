package com.sarkarifit.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sarkarifit.config.AppProperties;
import com.sarkarifit.support.TestAppProperties;
import com.sarkarifit.user.entity.Role;
import com.sarkarifit.user.entity.UserEntity;
import com.sarkarifit.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerUnitTest {

    @Mock
    private UserRepository userRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void doesNothingWhenBootstrapDisabled() {
        AppProperties props = TestAppProperties.create(
                "disclaimer", "unit-test-only-hmac-secret-with-more-than-32-bytes", 20);
        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder, clock);

        runner.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }

    @Test
    void failsFastWhenEnabledWithoutStrongPassword() {
        AppProperties props = propertiesWithAdmin(true, "admin@example.com", "short");
        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder, clock);

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 12 characters");
    }

    @Test
    void createsVerifiedAdminWhenEnabledAndMissing() {
        AppProperties props = propertiesWithAdmin(true, "admin@example.com", "StrongAdminPass#123");
        when(userRepository.existsByEmailNormalized("admin@example.com")).thenReturn(false);
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminBootstrapRunner runner = new AdminBootstrapRunner(props, userRepository, passwordEncoder, clock);
        runner.run(new DefaultApplicationArguments());

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(captor.capture());
        UserEntity created = captor.getValue();
        assertThat(created.getRole()).isEqualTo(Role.ADMIN);
        assertThat(created.isEmailVerified()).isTrue();
        assertThat(passwordEncoder.matches("StrongAdminPass#123", created.getPasswordHash())).isTrue();
    }

    private AppProperties propertiesWithAdmin(boolean enabled, String email, String password) {
        return new AppProperties(
                "sarkarifit-backend",
                "0.1.0",
                "disclaimer",
                "http://localhost:8080",
                new AppProperties.Mail("no-reply@sarkarifit.local"),
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Security(
                        new AppProperties.Security.Jwt(
                                "unit-test-only-hmac-secret-with-more-than-32-bytes",
                                "sarkarifit-ai",
                                Duration.ofMinutes(15)),
                        new AppProperties.Security.TokenTtl(Duration.ofDays(14)),
                        new AppProperties.Security.TokenTtl(Duration.ofHours(24)),
                        new AppProperties.Security.TokenTtl(Duration.ofHours(1)),
                        new AppProperties.Security.Cookie(false, "Lax"),
                        new AppProperties.Security.RateLimit(
                                new AppProperties.Security.RateLimit.Auth(20, Duration.ofMinutes(1))),
                        new AppProperties.Security.Bootstrap(
                                new AppProperties.Security.Bootstrap.Admin(enabled, email, password))));
    }
}
