package com.sarkarifit.notification;

import com.sarkarifit.config.AppProperties;
import jakarta.mail.MessagingException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

@Service
public class AlertMailer {
    private final JavaMailSender smtp;
    private final AppProperties properties;

    public AlertMailer(JavaMailSender smtp, AppProperties properties) {
        this.smtp = smtp;
        this.properties = properties;
    }

    public void send(String address, UUID subscription, String frequency, List<AlertEligibility.Content> items)
            throws MessagingException {
        String subject = switch (frequency) {
            case "DAILY_DIGEST" -> "SarkariFit AI daily job digest";
            case "WEEKLY_DIGEST" -> "SarkariFit AI weekly job digest";
            default -> "SarkariFit AI job alert";
        };
        String base = properties.publicBaseUrl().replaceFirst("/+$", "");
        String unsubscribe = base + "/api/v1/email-alerts/unsubscribe?token=" + subscription;
        String preferences = base + "/api/v1/preferences/notifications";
        var plain = new StringBuilder(subject).append("\n\n");
        var html = new StringBuilder("<html><body><h1>").append(subject).append("</h1><ul>");
        for (var item : items) {
            String label = switch (item.kind()) {
                case "MATCH" -> "Matching recruitment";
                case "CONDITIONAL_MATCH" -> "Conditional match";
                case "AMENDMENT" -> "Amended recruitment";
                case "CANCELLATION" -> "Cancelled recruitment";
                case "DEADLINE_1" -> "Application deadline in 1 day";
                case "DEADLINE_3" -> "Application deadline in 3 days";
                case "DEADLINE_7" -> "Application deadline in 7 days";
                default -> throw new IllegalArgumentException("Unknown alert kind.");
            };
            plain.append(label).append(": ").append(item.title()).append("\nOfficial notice: ").append(item.url()).append("\n\n");
            html.append("<li>").append(label).append(": ").append(HtmlUtils.htmlEscape(item.title()))
                    .append(" &mdash; <a href=\"").append(HtmlUtils.htmlEscape(item.url())).append("\">Official notice</a></li>");
        }
        plain.append(properties.disclaimer()).append("\nPreferences: ").append(preferences).append("\nUnsubscribe: ").append(unsubscribe);
        html.append("</ul><p>").append(HtmlUtils.htmlEscape(properties.disclaimer())).append("</p><p><a href=\"")
                .append(HtmlUtils.htmlEscape(preferences)).append("\">Preferences</a> | <a href=\"")
                .append(HtmlUtils.htmlEscape(unsubscribe)).append("\">Unsubscribe</a></p></body></html>");
        var message = smtp.createMimeMessage();
        var helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
        helper.setFrom(properties.mail().from());
        helper.setTo(address);
        helper.setSubject(subject);
        helper.setText(plain.toString(), html.toString());
        smtp.send(message);
    }
}
