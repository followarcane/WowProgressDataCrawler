package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class LfgSourceSupport {

    private LfgSourceSupport() {
    }

    public static String dedupeKey(CharacterInfo c) {
        return normalize(c.getRegion()) + "|" + realmSlug(c.getRealm()) + "|" + normalize(c.getName());
    }

    public static String dedupeKey(String region, String realm, String name) {
        return normalize(region) + "|" + realmSlug(realm) + "|" + normalize(name);
    }

    public static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    /** Lowercase, spaces→hyphens, strip apostrophes — stable realm identity. */
    public static String realmSlug(String realm) {
        if (realm == null) {
            return "";
        }
        return realm.trim()
                .toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace("\u2019", "")
                .replace(' ', '-');
    }

    public static List<String> parseSources(String sourcesCsv) {
        if (sourcesCsv == null || sourcesCsv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(sourcesCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    public static String joinSources(Iterable<String> sources) {
        Set<String> unique = new LinkedHashSet<>();
        for (String s : sources) {
            if (s != null && !s.isBlank()) {
                unique.add(s.trim());
            }
        }
        return String.join(",", unique);
    }

    public static boolean hasSource(CharacterInfo c, LfgSource source) {
        List<String> sources = parseSources(c.getSources());
        if (sources.isEmpty() && c.getSource() != null) {
            sources = List.of(c.getSource());
        }
        return sources.contains(source.name());
    }

    public static void applySources(CharacterInfo c, LfgSource... sources) {
        List<String> names = new ArrayList<>();
        for (LfgSource s : sources) {
            names.add(s.name());
        }
        String joined = joinSources(names);
        c.setSources(joined);
        // Primary: prefer WoWProgress when both present
        if (names.contains(LfgSource.WOWPROGRESS.name())) {
            c.setSource(LfgSource.WOWPROGRESS.name());
        } else if (!names.isEmpty()) {
            c.setSource(names.get(0));
        }
    }

    public static void mergeSourceOnto(CharacterInfo target, CharacterInfo incoming) {
        List<String> merged = new ArrayList<>(parseSources(target.getSources()));
        if (merged.isEmpty() && target.getSource() != null) {
            merged.add(target.getSource());
        }
        merged.addAll(parseSources(incoming.getSources()));
        if (incoming.getSource() != null) {
            merged.add(incoming.getSource());
        }
        String joined = joinSources(merged);
        target.setSources(joined);
        if (joined.contains(LfgSource.WOWPROGRESS.name())) {
            target.setSource(LfgSource.WOWPROGRESS.name());
        } else if (target.getSource() == null) {
            target.setSource(incoming.getSource());
        }

        if (isBlank(target.getCommentary()) && !isBlank(incoming.getCommentary())
                && !"No Commentary Available".equals(incoming.getCommentary())) {
            target.setCommentary(incoming.getCommentary());
        }
        if (isMissingLanguage(target.getLanguages()) && !isMissingLanguage(incoming.getLanguages())) {
            target.setLanguages(incoming.getLanguages());
        }
        if (isBlank(target.getRanking()) && !isBlank(incoming.getRanking())) {
            target.setRanking(incoming.getRanking());
        }
        if (isBlank(target.getItemLevel()) && !isBlank(incoming.getItemLevel())) {
            target.setItemLevel(incoming.getItemLevel());
        }
        // RIO may only have put ilvl into ranking historically — promote into itemLevel
        if (isBlank(target.getItemLevel()) && looksLikeItemLevel(incoming.getRanking())) {
            target.setItemLevel(incoming.getRanking());
        }
        if (isBlank(target.getItemLevel()) && looksLikeItemLevel(target.getRanking())) {
            target.setItemLevel(target.getRanking());
        }
        if ((isBlank(target.getGuild()) || "No Guild".equals(target.getGuild()))
                && !isBlank(incoming.getGuild())) {
            target.setGuild(incoming.getGuild());
        }
        // Keep earliest known open time across sources
        target.setLfgOpenedAt(LfgOpenedAtParser.pickBest(target.getLfgOpenedAt(), incoming.getLfgOpenedAt()));

        // Prefer RIO structured schedule when present; WP only fills commitment days on enrich.
        applyScheduleFromRio(target, incoming);
    }

    /**
     * Copy Raider.IO schedule/commitment onto the merged row when the incoming
     * (RIO) side has any of those fields. Never overwrite with nulls from WP.
     */
    public static void applyScheduleFromRio(CharacterInfo target, CharacterInfo incoming) {
        if (incoming == null) {
            return;
        }
        if (!isBlank(incoming.getScheduleTimezone())) {
            target.setScheduleTimezone(incoming.getScheduleTimezone());
        }
        if (!isBlank(incoming.getScheduleType())) {
            target.setScheduleType(incoming.getScheduleType());
        }
        if (!isBlank(incoming.getScheduleDays())) {
            target.setScheduleDays(incoming.getScheduleDays());
        }
        if (incoming.getCommitmentDaysMin() != null) {
            target.setCommitmentDaysMin(incoming.getCommitmentDaysMin());
        }
        if (incoming.getCommitmentDaysMax() != null) {
            target.setCommitmentDaysMax(incoming.getCommitmentDaysMax());
        }
        if (incoming.getCommitmentHoursMin() != null) {
            target.setCommitmentHoursMin(incoming.getCommitmentHoursMin());
        }
        if (incoming.getCommitmentHoursMax() != null) {
            target.setCommitmentHoursMax(incoming.getCommitmentHoursMax());
        }
    }

    /**
     * Carry forward first-seen times across snapshot replace, and default missing to now.
     */
    public static void preserveOpenedAt(List<CharacterInfo> incoming, List<CharacterInfo> existing) {
        Map<String, Instant> prev = new HashMap<>();
        if (existing != null) {
            for (CharacterInfo c : existing) {
                if (c.getLfgOpenedAt() != null) {
                    prev.put(dedupeKey(c), c.getLfgOpenedAt());
                }
            }
        }
        Instant now = Instant.now();
        for (CharacterInfo c : incoming) {
            Instant fromSource = c.getLfgOpenedAt();
            Instant fromPrev = prev.get(dedupeKey(c));
            Instant chosen = LfgOpenedAtParser.pickBest(fromSource, fromPrev);
            c.setLfgOpenedAt(chosen != null ? chosen : now);
        }
    }

    /** Equipped ilvl is typically 400–1000 in modern expansions; WP scores are often larger. */
    private static boolean looksLikeItemLevel(String value) {
        if (isBlank(value)) {
            return false;
        }
        try {
            int n = Integer.parseInt(value.trim().replaceAll("[^0-9].*$", ""));
            return n >= 400 && n <= 1000;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static String wowProgressUrl(String region, String realm, String name) {
        if (isBlank(region) || isBlank(realm) || isBlank(name)) {
            return null;
        }
        String encodedRealm = URLEncoder.encode(realm.replace(" ", "-"), StandardCharsets.UTF_8);
        String encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8);
        return "https://www.wowprogress.com/character/" + region.toLowerCase(Locale.ROOT)
                + "/" + encodedRealm + "/" + encodedName;
    }

    public static String raiderIoUrl(String region, String realm, String name) {
        if (isBlank(region) || isBlank(realm) || isBlank(name)) {
            return null;
        }
        // Raider.IO slugs drop apostrophes: Zul'jin → zuljin (not zul'jin / zul%27jin).
        String realmSlug = raiderIoRealmSlug(realm);
        String encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8);
        return "https://raider.io/characters/" + region.toLowerCase(Locale.ROOT)
                + "/" + realmSlug + "/" + encodedName;
    }

    /** Lowercase, spaces→hyphens, strip apostrophes (ASCII + curly). */
    public static String raiderIoRealmSlug(String realm) {
        if (realm == null) {
            return "";
        }
        return realm.trim()
                .toLowerCase(Locale.ROOT)
                .replace("'", "")
                .replace("\u2019", "")
                .replace(' ', '-');
    }

    /**
     * {@code true} = dil yok / işe yaramaz placeholder
     * ({@code null}, blank, {@code No Languages Available}, {@code n/a}, …).
     * {@code false} = gerçek değer var ({@code English}, {@code Turkish}, {@code en} mapped, …).
     */
    public static boolean isMissingLanguage(String languages) {
        if (isBlank(languages)) {
            return true;
        }
        String n = languages.trim().toLowerCase(Locale.ROOT);
        return "no languages available".equals(n)
                || "n/a".equals(n)
                || "unknown".equals(n)
                || "none".equals(n)
                || "-".equals(n)
                || "no info".equals(n);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
