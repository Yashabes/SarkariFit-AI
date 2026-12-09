package com.sarkarifit.support;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for integration tests backed by a real PostgreSQL + pgvector container
 * and an in-memory capturing {@link JavaMailSender}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AbstractPostgresIntegrationTest.CapturingMailConfig.class)
public abstract class AbstractPostgresIntegrationTest {

    private static final DockerImageName PGVECTOR_IMAGE = DockerImageName
            .parse("pgvector/pgvector:pg16")
            .asCompatibleSubstituteFor("postgres");

    private static final String EPHEMERAL_TEST_JWT_SECRET = generateEphemeralTestSecret();

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PGVECTOR_IMAGE)
            .withDatabaseName("sarkarifit_test")
            .withUsername("sarkarifit_test")
            .withPassword("sarkarifit_test_pw");

    static {
        POSTGRES.start();
    }

    private static String generateEphemeralTestSecret() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.security.jwt.secret", () -> EPHEMERAL_TEST_JWT_SECRET);
    }

    @TestConfiguration
    static class CapturingMailConfig {
        @Bean
        @Primary
        public CapturingJavaMailSender capturingJavaMailSender() {
            return new CapturingJavaMailSender();
        }
    }

    /**
     * Thread-safe test double that captures all outgoing {@link MimeMessage}s in memory.
     */
    public static class CapturingJavaMailSender implements JavaMailSender {

        private final Session session = Session.getInstance(new Properties());
        private final List<MimeMessage> sentMessages = new CopyOnWriteArrayList<>();

        @Override
        public MimeMessage createMimeMessage() {
            return new MimeMessage(session);
        }

        @Override
        public MimeMessage createMimeMessage(InputStream contentStream) throws MailException {
            try {
                return new MimeMessage(session, contentStream);
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to parse MimeMessage", ex);
            }
        }

        @Override
        public void send(MimeMessage mimeMessage) throws MailException {
            sentMessages.add(mimeMessage);
        }

        @Override
        public void send(MimeMessage... mimeMessages) throws MailException {
            for (MimeMessage message : mimeMessages) {
                sentMessages.add(message);
            }
        }

        @Override
        public void send(SimpleMailMessage simpleMessage) throws MailException {
            // Unused; MimeMessage path is used
        }

        @Override
        public void send(SimpleMailMessage... simpleMessages) throws MailException {
            // Unused; MimeMessage path is used
        }

        public List<MimeMessage> getSentMessages() {
            return List.copyOf(sentMessages);
        }

        public void clear() {
            sentMessages.clear();
        }
    }
}
