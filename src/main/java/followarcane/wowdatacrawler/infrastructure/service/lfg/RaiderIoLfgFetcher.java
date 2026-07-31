package followarcane.wowdatacrawler.infrastructure.service.lfg;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.time.Instant;

/**
 * Raider.IO LFG (recruitment) list fetcher.
 * <p>
 * Official {@code /api/v1} has no LFG listing. The site SPA uses the unofficial
 * {@code GET /api/recruitment/recent-profiles} (and featured) endpoints — limit must be 5–20.
 */
@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class RaiderIoLfgFetcher implements LfgFetcher {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${lfg.sources.raiderio.enabled:true}")
    private boolean enabled;

    @Value("${properties.raiderio.lfg.recent-url:https://raider.io/api/recruitment/recent-profiles}")
    private String recentUrl;

    @Value("${properties.raiderio.lfg.featured-url:https://raider.io/api/recruitment/featured-profiles}")
    private String featuredUrl;

    @Value("${properties.raiderio.lfg.limit:20}")
    private int limit;

    @Value("${properties.raiderio.lfg.regions:eu,us}")
    private String regionsCsv;

    @Value("${properties.raiderio.lfg.delay-ms:200}")
    private long requestDelayMs;

    @Override
    public LfgSource source() {
        return LfgSource.RAIDERIO;
    }

    @Override
    public LfgFetchResult fetch() {
        if (!enabled) {
            log.info("[LFG_CRAWL] source=RAIDERIO disabled");
            return LfgFetchResult.disabled(LfgSource.RAIDERIO);
        }

        int clampedLimit = Math.max(5, Math.min(20, limit));
        List<String> regions = Arrays.stream(regionsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toList());

        Map<String, CharacterInfo> byKey = new LinkedHashMap<>();
        int failures = 0;

        for (String region : regions) {
            try {
                sleepQuietly(requestDelayMs);
                mergeProfiles(byKey, fetchProfiles(recentUrl, region, clampedLimit));
                sleepQuietly(requestDelayMs);
                mergeProfiles(byKey, fetchProfiles(featuredUrl, region, clampedLimit));
            } catch (Exception e) {
                failures++;
                log.warn("[LFG_CRAWL] source=RAIDERIO region={} failed: {}", region, e.getMessage());
            }
        }

        List<CharacterInfo> list = new ArrayList<>(byKey.values());
        if (list.isEmpty()) {
            String msg = failures > 0
                    ? "Raider.IO recruitment returned no character profiles"
                    : "Raider.IO recruitment empty";
            log.error("[LFG_CRAWL] source=RAIDERIO {}", msg);
            return LfgFetchResult.fail(LfgSource.RAIDERIO, msg);
        }

        log.info("[LFG_CRAWL] source=RAIDERIO fetched={} regions={}", list.size(), regions);
        return LfgFetchResult.ok(LfgSource.RAIDERIO, list);
    }

    private void mergeProfiles(Map<String, CharacterInfo> byKey, List<CharacterInfo> batch) {
        for (CharacterInfo info : batch) {
            byKey.putIfAbsent(LfgSourceSupport.dedupeKey(info), info);
        }
    }

    private List<CharacterInfo> fetchProfiles(String baseUrl, String region, int limit) throws Exception {
        String url = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("limit", limit)
                .queryParam("region", region)
                .toUriString();

        HttpHeaders headers = new HttpHeaders();
        headers.set("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
        headers.set("Accept", "application/json");

        ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
        if (response.getBody() == null || response.getBody().isBlank()) {
            return List.of();
        }

        JsonNode root = objectMapper.readTree(response.getBody());
        JsonNode profiles = root.path("profiles");
        if (!profiles.isArray()) {
            return List.of();
        }

        List<CharacterInfo> result = new ArrayList<>();
        for (JsonNode entry : profiles) {
            CharacterInfo info = mapCharacterProfile(entry);
            if (info != null) {
                result.add(info);
            }
        }
        return result;
    }

    private CharacterInfo mapCharacterProfile(JsonNode entry) {
        JsonNode profile = entry.path("profile");
        if (!"character".equals(profile.path("entity_type").asText())) {
            return null;
        }

        JsonNode characters = entry.path("characters");
        if (!characters.isArray() || characters.isEmpty()) {
            return null;
        }

        JsonNode characterNode = null;
        for (JsonNode slot : characters) {
            if (slot.path("ordinal").asInt(-1) == 0) {
                characterNode = slot.path("character");
                break;
            }
        }
        if (characterNode == null || characterNode.isMissingNode()) {
            characterNode = characters.get(0).path("character");
        }
        if (characterNode == null || characterNode.isMissingNode()) {
            return null;
        }

        String name = characterNode.path("name").asText(null);
        String region = characterNode.path("region").path("slug").asText(null);
        String realm = characterNode.path("realm").path("name").asText(null);
        if (name == null || region == null || realm == null) {
            return null;
        }

        String guild = null;
        JsonNode guildNode = characterNode.path("guild");
        if (guildNode.isObject() && !guildNode.path("name").isMissingNode()) {
            guild = guildNode.path("name").asText(null);
        }

        int ilvl = characterNode.path("itemLevelEquipped").asInt(0);
        String itemLevel = ilvl > 0 ? String.valueOf(ilvl) : null;

        String caption = profile.path("caption").asText(null);
        String commentary = (caption == null || caption.isBlank())
                ? "No Commentary Available"
                : caption.trim();
        if (commentary.length() > 1997) {
            commentary = commentary.substring(0, 1997) + "..";
        }

        List<String> langs = LfgLanguageMapper.collectNonBlank(
                profile.path("language_0").asText(""),
                profile.path("language_1").asText(""),
                profile.path("language_2").asText(""));
        String mapped = LfgLanguageMapper.toDisplayCsv(langs);
        String languages = (mapped == null || mapped.isBlank())
                ? "No Languages Available"
                : mapped;

        CharacterInfo info = CharacterInfo.builder()
                .name(name)
                .guild(guild)
                .region(region.toUpperCase(Locale.ROOT))
                .realm(realm)
                .itemLevel(itemLevel)
                .ranking(itemLevel)
                .commentary(commentary)
                .languages(languages)
                .lfgOpenedAt(extractOpenedAt(entry, profile))
                .isRussian(false)
                .build();
        applySchedule(info, entry, profile);
        LfgSourceSupport.applySources(info, LfgSource.RAIDERIO);
        return info;
    }

    /**
     * Maps Raider.IO LFG schedule + commitment fields onto CharacterInfo.
     * Schedule object may sit on the entry or nested under profile.
     */
    private void applySchedule(CharacterInfo info, JsonNode entry, JsonNode profile) {
        info.setScheduleTimezone(firstNonBlank(
                textOrNull(profile, "schedule_timezone"),
                textOrNull(profile, "scheduleTimezone")));

        info.setCommitmentDaysMin(intOrNull(profile, "commitment_days_min", "commitmentDaysMin"));
        info.setCommitmentDaysMax(intOrNull(profile, "commitment_days_max", "commitmentDaysMax"));
        info.setCommitmentHoursMin(intOrNull(profile, "commitment_hours_min", "commitmentHoursMin"));
        info.setCommitmentHoursMax(intOrNull(profile, "commitment_hours_max", "commitmentHoursMax"));

        JsonNode schedule = firstObject(entry.path("schedule"), profile.path("schedule"));
        if (schedule == null) {
            return;
        }

        info.setScheduleType(firstNonBlank(
                textOrNull(schedule, "type"),
                textOrNull(schedule, "schedule_type")));

        JsonNode days = schedule.path("days");
        if (!days.isArray() || days.isEmpty()) {
            return;
        }

        try {
            List<Map<String, Object>> mapped = new ArrayList<>();
            for (JsonNode day : days) {
                Map<String, Object> row = new LinkedHashMap<>();
                Integer dayOfWeek = intOrNull(day, "day_of_week", "dayOfWeek");
                Integer startMinutes = intOrNull(day, "start_minutes", "startMinutes");
                Integer endMinutes = intOrNull(day, "end_minutes", "endMinutes");
                Boolean optional = boolOrNull(day, "is_optional", "optional", "isOptional");
                if (dayOfWeek == null && startMinutes == null && endMinutes == null) {
                    continue;
                }
                row.put("dayOfWeek", dayOfWeek);
                row.put("startMinutes", startMinutes);
                row.put("endMinutes", endMinutes);
                row.put("optional", optional != null ? optional : Boolean.FALSE);
                mapped.add(row);
            }
            if (!mapped.isEmpty()) {
                info.setScheduleDays(objectMapper.writeValueAsString(mapped));
            }
        } catch (Exception e) {
            log.debug("[LFG_CRAWL] source=RAIDERIO schedule days serialize failed: {}", e.getMessage());
        }
    }

    private static JsonNode firstObject(JsonNode a, JsonNode b) {
        if (a != null && a.isObject() && !a.isEmpty()) {
            return a;
        }
        if (b != null && b.isObject() && !b.isEmpty()) {
            return b;
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static Integer intOrNull(JsonNode node, String... fields) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        for (String field : fields) {
            JsonNode v = node.path(field);
            if (v.isMissingNode() || v.isNull()) {
                continue;
            }
            if (v.isIntegralNumber()) {
                return v.asInt();
            }
            if (v.isNumber()) {
                return (int) Math.round(v.asDouble());
            }
            String t = v.asText(null);
            if (t != null && !t.isBlank()) {
                try {
                    return Integer.parseInt(t.trim());
                } catch (NumberFormatException ignored) {
                    // try next field
                }
            }
        }
        return null;
    }

    private static Boolean boolOrNull(JsonNode node, String... fields) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        for (String field : fields) {
            JsonNode v = node.path(field);
            if (v.isMissingNode() || v.isNull()) {
                continue;
            }
            if (v.isBoolean()) {
                return v.asBoolean();
            }
            String t = v.asText(null);
            if (t != null && !t.isBlank()) {
                if ("true".equalsIgnoreCase(t) || "1".equals(t)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(t) || "0".equals(t)) {
                    return Boolean.FALSE;
                }
            }
        }
        return null;
    }

    private static Instant extractOpenedAt(JsonNode entry, JsonNode profile) {
        Instant fromProfile = LfgOpenedAtParser.pickBest(
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "created_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "createdAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "published_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "publishedAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "activated_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "activatedAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "updated_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "updatedAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "timestamp"))
        );
        Instant fromEntry = LfgOpenedAtParser.pickBest(
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "created_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "createdAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "published_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "timestamp")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "updated_at"))
        );
        // created/published preferred via pickBest (earliest). Prefer created over updated when both exist:
        Instant created = LfgOpenedAtParser.pickBest(
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "created_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "createdAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "published_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(profile, "publishedAt")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "created_at")),
                LfgOpenedAtParser.parseFlexible(textOrNull(entry, "published_at"))
        );
        if (created != null) {
            return created;
        }
        return LfgOpenedAtParser.pickBest(fromProfile, fromEntry);
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        if (v.isNumber()) {
            return v.asText();
        }
        String t = v.asText(null);
        return t != null && !t.isBlank() ? t : null;
    }

    private static void sleepQuietly(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
