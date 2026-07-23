package followarcane.wowdatacrawler.infrastructure.service.lfg;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Raider.IO recruitment profiles expose ISO-ish codes ({@code en}, {@code de}).
 * Guild filters / Discord embeds expect FE labels ({@code English}, {@code German}).
 */
public final class LfgLanguageMapper {

    private static final Map<String, String> CODE_TO_LABEL = Map.ofEntries(
            Map.entry("en", "English"),
            Map.entry("eng", "English"),
            Map.entry("de", "German"),
            Map.entry("deu", "German"),
            Map.entry("ger", "German"),
            Map.entry("fr", "French"),
            Map.entry("fra", "French"),
            Map.entry("fre", "French"),
            Map.entry("es", "Spanish"),
            Map.entry("spa", "Spanish"),
            Map.entry("ru", "Russian"),
            Map.entry("rus", "Russian"),
            Map.entry("tr", "Turkish"),
            Map.entry("tur", "Turkish"),
            Map.entry("pt", "Portuguese"),
            Map.entry("por", "Portuguese"),
            Map.entry("it", "Italian"),
            Map.entry("ita", "Italian"),
            Map.entry("pl", "Polish"),
            Map.entry("pol", "Polish"),
            Map.entry("nl", "Dutch"),
            Map.entry("nld", "Dutch"),
            Map.entry("zh", "Chinese"),
            Map.entry("cn", "Chinese"),
            Map.entry("ko", "Korean"),
            Map.entry("kor", "Korean"),
            Map.entry("ja", "Japanese"),
            Map.entry("jpn", "Japanese"),
            Map.entry("sv", "Swedish"),
            Map.entry("swe", "Swedish"),
            Map.entry("no", "Norwegian"),
            Map.entry("nor", "Norwegian"),
            Map.entry("da", "Danish"),
            Map.entry("dan", "Danish"),
            Map.entry("fi", "Finnish"),
            Map.entry("fin", "Finnish"),
            Map.entry("cs", "Czech"),
            Map.entry("cze", "Czech"),
            Map.entry("hu", "Hungarian"),
            Map.entry("hun", "Hungarian"),
            Map.entry("ro", "Romanian"),
            Map.entry("ron", "Romanian"),
            Map.entry("uk", "Ukrainian"),
            Map.entry("ukr", "Ukrainian"),
            Map.entry("ar", "Arabic"),
            Map.entry("ara", "Arabic"),
            Map.entry("el", "Greek"),
            Map.entry("gre", "Greek"),
            Map.entry("he", "Hebrew"),
            Map.entry("heb", "Hebrew"),
            Map.entry("bg", "Bulgarian"),
            Map.entry("bul", "Bulgarian"),
            Map.entry("hr", "Croatian"),
            Map.entry("hrv", "Croatian"),
            Map.entry("sr", "Serbian"),
            Map.entry("srp", "Serbian"),
            Map.entry("sh", "Serbian"),
            Map.entry("bs", "Bosnian"),
            Map.entry("bos", "Bosnian"),
            Map.entry("sk", "Slovak"),
            Map.entry("slk", "Slovak"),
            Map.entry("sl", "Slovenian"),
            Map.entry("slv", "Slovenian"),
            Map.entry("lv", "Latvian"),
            Map.entry("lav", "Latvian"),
            Map.entry("lt", "Lithuanian"),
            Map.entry("lit", "Lithuanian"),
            Map.entry("et", "Estonian"),
            Map.entry("est", "Estonian"),
            Map.entry("tw", "Taiwanese"),
            Map.entry("zh-tw", "Taiwanese"),
            Map.entry("fa", "Iranian"),
            Map.entry("per", "Iranian"),
            Map.entry("persian", "Iranian")
    );

    private LfgLanguageMapper() {
    }

    /** Map raw RIO codes / labels → comma-separated FE labels. Empty → null (caller sets placeholder). */
    public static String toDisplayCsv(List<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            return null;
        }
        Set<String> labels = new LinkedHashSet<>();
        for (String raw : rawCodes) {
            String label = toDisplayLabel(raw);
            if (label != null) {
                labels.add(label);
            }
        }
        if (labels.isEmpty()) {
            return null;
        }
        return String.join(", ", labels);
    }

    public static String toDisplayLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        String mapped = CODE_TO_LABEL.get(key);
        if (mapped != null) {
            return mapped;
        }
        // Already a full name from somewhere else
        if (key.length() > 2) {
            return Character.toUpperCase(raw.trim().charAt(0)) + raw.trim().substring(1).toLowerCase(Locale.ROOT);
        }
        // Unknown 2-letter ISO — do not pass raw codes into the feed
        return null;
    }

    public static List<String> collectNonBlank(String... values) {
        List<String> out = new ArrayList<>();
        if (values == null) {
            return out;
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                out.add(v.trim());
            }
        }
        return out;
    }
}
