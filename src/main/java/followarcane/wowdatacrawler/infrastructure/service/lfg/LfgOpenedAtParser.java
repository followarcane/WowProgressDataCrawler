package followarcane.wowdatacrawler.infrastructure.service.lfg;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses LFG "opened / posted" timestamps from RIO JSON and WowProgress HTML. */
public final class LfgOpenedAtParser {

    private static final Pattern RELATIVE = Pattern.compile(
            "(?i)\\b(\\d+)\\s*(second|minute|hour|day|week|month|year)s?\\s*ago\\b");
    private static final Pattern EPOCH_MS = Pattern.compile("^\\d{12,13}$");
    private static final Pattern EPOCH_S = Pattern.compile("^\\d{10}$");

    private LfgOpenedAtParser() {
    }

    public static Instant parseFlexible(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();

        if (EPOCH_MS.matcher(s).matches()) {
            return Instant.ofEpochMilli(Long.parseLong(s));
        }
        if (EPOCH_S.matcher(s).matches()) {
            return Instant.ofEpochSecond(Long.parseLong(s));
        }

        Instant relative = parseRelative(s);
        if (relative != null) {
            return relative;
        }

        try {
            return Instant.parse(s);
        } catch (DateTimeParseException ignored) {
            // continue
        }
        try {
            return OffsetDateTime.parse(s, DateTimeFormatter.ISO_DATE_TIME).toInstant();
        } catch (DateTimeParseException ignored) {
            // continue
        }
        try {
            return LocalDateTime.parse(s, DateTimeFormatter.ISO_DATE_TIME).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            // continue
        }
        try {
            // e.g. 2026-07-23 10:04:00
            return LocalDateTime.parse(s.replace(' ', 'T')).toInstant(ZoneOffset.UTC);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static Instant parseRelative(String raw) {
        Matcher m = RELATIVE.matcher(raw.trim());
        if (!m.find()) {
            return null;
        }
        long n = Long.parseLong(m.group(1));
        String unit = m.group(2).toLowerCase(Locale.ROOT);
        Instant now = Instant.now();
        return switch (unit) {
            case "second" -> now.minusSeconds(n);
            case "minute" -> now.minusSeconds(n * 60);
            case "hour" -> now.minusSeconds(n * 3600);
            case "day" -> now.minusSeconds(n * 86400);
            case "week" -> now.minusSeconds(n * 86400 * 7);
            case "month" -> now.minusSeconds(n * 86400 * 30);
            case "year" -> now.minusSeconds(n * 86400 * 365);
            default -> null;
        };
    }

    /** Prefer true open/create times over last-updated. */
    public static Instant pickBest(Instant... candidates) {
        Instant best = null;
        for (Instant c : candidates) {
            if (c == null) {
                continue;
            }
            if (best == null || c.isBefore(best)) {
                best = c;
            }
        }
        return best;
    }
}
