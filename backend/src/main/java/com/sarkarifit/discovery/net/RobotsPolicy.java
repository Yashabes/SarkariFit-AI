package com.sarkarifit.discovery.net;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

record RobotsPolicy(List<RobotsPolicy.Rule> rules, int delaySeconds) {

    private static final String BOT = "sarkarifit-discovery";

    static RobotsPolicy parse(byte[] body) {
        var groups = new ArrayList<Group>();
        Group group = null;
        boolean fields = false;
        for (String line : new String(body, StandardCharsets.UTF_8).replace("\uFEFF", "").lines().toList()) {
            int hash = line.indexOf('#');
            String text = (hash < 0 ? line : line.substring(0, hash)).strip();
            int separator = text.indexOf(':');
            if (separator < 0) {
                continue;
            }
            String directive = text.substring(0, separator).strip().toLowerCase(Locale.ROOT);
            String value = text.substring(separator + 1).strip();
            if ("user-agent".equals(directive)) {
                if (group == null || fields) {
                    group = new Group();
                    groups.add(group);
                    fields = false;
                }
                group.agents.add(value.toLowerCase(Locale.ROOT));
            } else if (group != null && List.of("allow", "disallow", "crawl-delay").contains(directive)) {
                fields = true;
                if ("crawl-delay".equals(directive)) {
                    try {
                        group.delay = Math.max(group.delay, (int) Math.ceil(Double.parseDouble(value)));
                    } catch (NumberFormatException ignored) {
                        throw new DiscoveryFailure("ROBOTS_INVALID");
                    }
                } else if (value.startsWith("/")) {
                    group.rules.add(new Rule(octets(value), "allow".equals(directive)));
                }
            }
        }

        var exact = groups.stream().filter(g -> g.agents.contains(BOT)).toList();
        var selected = exact.isEmpty() ? groups.stream().filter(g -> g.agents.contains("*")).toList() : exact;
        return new RobotsPolicy(selected.stream().flatMap(g -> g.rules.stream()).toList(),
                selected.stream().mapToInt(g -> g.delay).max().orElse(0));
    }

    boolean permits(URI uri) {
        String path = octets(uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
        return rules.stream().filter(rule -> matches(rule.path(), path))
                .max(Comparator.comparingInt((Rule rule) -> rule.path().replace("*", "").replace("$", "").length())
                        .thenComparing(Rule::allow)).map(Rule::allow).orElse(true);
    }

    private static String octets(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '%' && i + 2 < text.length()) {
                int hi = Character.digit(text.charAt(i + 1), 16);
                int lo = Character.digit(text.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    char decoded = (char) (hi * 16 + lo);
                    if (decoded >= 'A' && decoded <= 'Z' || decoded >= 'a' && decoded <= 'z'
                            || decoded >= '0' && decoded <= '9' || "-._~".indexOf(decoded) >= 0) {
                        result.append(decoded);
                    } else {
                        result.append('%').append(Character.toUpperCase(text.charAt(i + 1)))
                                .append(Character.toUpperCase(text.charAt(i + 2)));
                    }
                    i += 2;
                    continue;
                }
            }
            if (ch > 127 || ch == ' ') {
                int cp = text.codePointAt(i);
                for (byte b : Character.toString(cp).getBytes(StandardCharsets.UTF_8)) {
                    result.append('%').append(java.util.HexFormat.of().withUpperCase().toHexDigits(b));
                }
                i += Character.charCount(cp) - 1;
            } else {
                result.append(ch);
            }
        }
        return result.toString();
    }

    private static boolean matches(String rule, String path) {
        boolean anchored = rule.endsWith("$");
        if (anchored) {
            rule = rule.substring(0, rule.length() - 1);
        } else if (!rule.endsWith("*")) {
            rule += "*";
        }
        int r = 0;
        int p = 0;
        int star = -1;
        int restart = 0;
        while (p < path.length()) {
            if (r < rule.length() && rule.charAt(r) == '*') {
                star = r++;
                restart = p;
            } else if (r < rule.length() && rule.charAt(r) == path.charAt(p)) {
                r++;
                p++;
            } else if (star >= 0) {
                r = star + 1;
                p = ++restart;
            } else {
                return false;
            }
        }
        while (r < rule.length() && rule.charAt(r) == '*') {
            r++;
        }
        return r == rule.length();
    }

    record Rule(String path, boolean allow) {}
    private static final class Group {
        final List<String> agents = new ArrayList<>();
        final List<Rule> rules = new ArrayList<>();
        int delay;
    }
}
