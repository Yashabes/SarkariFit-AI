package com.sarkarifit.ai.service;

import com.sarkarifit.ai.provider.ExtractionProvider.SourcePage;
import java.util.regex.Pattern;

public final class OfficialSourceRedactor {

    private static final Pattern EMAIL = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern INDIAN_MOBILE = Pattern.compile(
            "(?<![\\p{Alnum}/-])(?:\\+91[- .]?)?[6-9][0-9]{4}[- .]?[0-9]{5}(?![\\p{Alnum}/-])");
    private static final Pattern GROUPED_AADHAAR = Pattern.compile(
            "(?<![0-9])[2-9][0-9]{3}[ -][0-9]{4}[ -][0-9]{4}(?![0-9])");
    private static final Pattern PAN = Pattern.compile("(?i)\\b[a-z]{5}[0-9]{4}[a-z]\\b");

    private OfficialSourceRedactor() {}

    static SourcePage redact(SourcePage page) {
        return new SourcePage(page.page(), redactText(page.text()));
    }

    public static String redactText(String source) {
        String text = EMAIL.matcher(source).replaceAll("[REDACTED EMAIL]");
        text = INDIAN_MOBILE.matcher(text).replaceAll("[REDACTED PHONE]");
        text = GROUPED_AADHAAR.matcher(text).replaceAll("[REDACTED IDENTIFIER]");
        text = PAN.matcher(text).replaceAll("[REDACTED IDENTIFIER]");
        return text;
    }
}
