package com.sarkarifit.auth.service;

import com.sarkarifit.config.AppProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Sends transactional verification and password-reset emails via {@link JavaMailSender}.
 * Never logs raw tokens or personal email addresses.
 */
@Service
public class AuthEmailService {

    private static final Logger log = LoggerFactory.getLogger(AuthEmailService.class);

    private final JavaMailSender mailSender;
    private final AppProperties appProperties;

    public AuthEmailService(JavaMailSender mailSender, AppProperties appProperties) {
        this.mailSender = mailSender;
        this.appProperties = appProperties;
    }

    public void sendVerificationEmail(String recipientEmail, String fullName, String rawToken) {
        String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        String verificationUrl = stripTrailingSlash(appProperties.publicBaseUrl())
                + "/verify-email?token=" + encodedToken;

        String subject = "Verify your email address — SarkariFit AI";
        String plainText = buildVerificationPlainText(fullName, verificationUrl, rawToken);
        String html = buildVerificationHtml(fullName, verificationUrl, rawToken);

        sendMimeEmail(recipientEmail, subject, plainText, html, "verification");
    }

    public void sendPasswordResetEmail(String recipientEmail, String fullName, String rawToken) {
        String encodedToken = URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
        String resetUrl = stripTrailingSlash(appProperties.publicBaseUrl())
                + "/reset-password?token=" + encodedToken;

        String subject = "Reset your password — SarkariFit AI";
        String plainText = buildResetPlainText(fullName, resetUrl, rawToken);
        String html = buildResetHtml(fullName, resetUrl, rawToken);

        sendMimeEmail(recipientEmail, subject, plainText, html, "password-reset");
    }

    private void sendMimeEmail(
            String to, String subject, String plainText, String html, String emailKind) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(appProperties.mail().from());
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(plainText, html);
            mailSender.send(message);
        } catch (MessagingException | MailException ex) {
            log.warn("Failed to deliver {} email via SMTP: {}", emailKind, ex.getClass().getSimpleName());
        }
    }

    private String buildVerificationPlainText(String fullName, String verificationUrl, String rawToken) {
        return """
                Hello %s,

                Welcome to SarkariFit AI. Please verify your email address using the link below:
                %s

                Verification token (if entering manually): %s

                If you did not create this account, you can safely ignore this message.

                ---
                %s
                """.formatted(fullName, verificationUrl, rawToken, appProperties.disclaimer());
    }

    private String buildVerificationHtml(String fullName, String verificationUrl, String rawToken) {
        String safeName = HtmlUtils.htmlEscape(fullName);
        String safeUrl = HtmlUtils.htmlEscape(verificationUrl);
        String safeToken = HtmlUtils.htmlEscape(rawToken);
        String safeDisclaimer = HtmlUtils.htmlEscape(appProperties.disclaimer());
        return """
                <html>
                  <body style="font-family: Arial, sans-serif; color: #1f2937;">
                    <h2>Verify your SarkariFit AI email address</h2>
                    <p>Hello %s,</p>
                    <p>Thank you for registering with SarkariFit AI. Confirm your email address by opening the link below:</p>
                    <p><a href="%s">Verify Email Address</a></p>
                    <p>Or use verification token: <code>%s</code></p>
                    <p style="font-size: 12px; color: #6b7280; margin-top: 24px;">%s</p>
                  </body>
                </html>
                """.formatted(safeName, safeUrl, safeToken, safeDisclaimer);
    }

    private String buildResetPlainText(String fullName, String resetUrl, String rawToken) {
        return """
                Hello %s,

                We received a request to reset your SarkariFit AI password. Open the link below to continue:
                %s

                Reset token (if entering manually): %s

                This token expires shortly. If you did not request a reset, you can ignore this email.

                ---
                %s
                """.formatted(fullName, resetUrl, rawToken, appProperties.disclaimer());
    }

    private String buildResetHtml(String fullName, String resetUrl, String rawToken) {
        String safeName = HtmlUtils.htmlEscape(fullName);
        String safeUrl = HtmlUtils.htmlEscape(resetUrl);
        String safeToken = HtmlUtils.htmlEscape(rawToken);
        String safeDisclaimer = HtmlUtils.htmlEscape(appProperties.disclaimer());
        return """
                <html>
                  <body style="font-family: Arial, sans-serif; color: #1f2937;">
                    <h2>Reset your SarkariFit AI password</h2>
                    <p>Hello %s,</p>
                    <p>Use the link below to set a new password for your account:</p>
                    <p><a href="%s">Reset Password</a></p>
                    <p>Or use reset token: <code>%s</code></p>
                    <p>If you did not request a password reset, no action is required.</p>
                    <p style="font-size: 12px; color: #6b7280; margin-top: 24px;">%s</p>
                  </body>
                </html>
                """.formatted(safeName, safeUrl, safeToken, safeDisclaimer);
    }

    private String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
