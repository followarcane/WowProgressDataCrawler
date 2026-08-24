package followarcane.wowdatacrawler.infrastructure.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.RaidProgression;
import followarcane.wowdatacrawler.domain.model.RaiderIOData;
import followarcane.wowdatacrawler.infrastructure.repository.RaiderIODataRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class RaiderIOService {

    private final RaiderIODataRepository raiderIODataRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Value("${properties.raiderio.url}")
    private String raiderIOUrl;

    @Value("${properties.raiderio.delay-ms:150}")
    private long requestDelayMs;

    /** Display order: previous tier first, current tier below. */
    private static final List<String> CURRENT_RAIDS = Arrays.asList(
            "tier-mn-1",
            "the-venomous-abyss"
    );

    private static final Map<String, String> RAID_NAME_MAP = Map.of(
            "tier-mn-1", "VS/DR/MQD",
            "the-venomous-abyss", "The Venomous Abyss"
    );

    public void saveAll(List<RaiderIOData> raiderIODataList) {
        raiderIODataRepository.saveAll(raiderIODataList);
    }

    public void deleteAll() {
        raiderIODataRepository.deleteAll();
    }

    private String calculateBestProgression(Map<String, Object> raidData) {
        int totalBosses = (int) raidData.get("total_bosses");
        int mythicKills = (int) raidData.get("mythic_bosses_killed");
        int heroicKills = (int) raidData.get("heroic_bosses_killed");
        int normalKills = (int) raidData.get("normal_bosses_killed");

        if (mythicKills > 0) {
            return String.format("%d/%dM", mythicKills, totalBosses);
        }
        if (heroicKills > 0) {
            return String.format("%d/%dH", heroicKills, totalBosses);
        }
        if (normalKills > 0) {
            return String.format("%d/%dN", normalKills, totalBosses);
        }
        return String.format("0/%dN", totalBosses);
    }

    public RaiderIOData fetchRaiderIOData(CharacterInfo info) {
        URI uri = UriComponentsBuilder.fromHttpUrl(raiderIOUrl)
                .queryParam("region", info.getRegion())
                .queryParam("realm", info.getRealm())
                .queryParam("name", info.getName())
                .queryParam("fields", "raid_progression,gear,mythic_plus_scores_by_season:current")
                .build()
                .encode()
                .toUri();

        RaiderIOData partialData = new RaiderIOData();
        partialData.setName(info.getName());
        partialData.setRegion(info.getRegion());
        partialData.setRealm(info.getRealm());

        try {
            ResponseEntity<String> response = restTemplate.getForEntity(uri, String.class);

            if (response.getStatusCodeValue() == 200 && response.hasBody()) {
                String body = response.getBody();
                partialData = objectMapper.readValue(body, RaiderIOData.class);

                Map<String, Object> responseBodyMap = objectMapper.readValue(body, new TypeReference<Map<String, Object>>() {
                });
                applyEquippedItemLevel(info, responseBodyMap);
                applyMythicPlusScore(partialData, responseBodyMap);
                Object raidProgressionNode = responseBodyMap.get("raid_progression");
                if (raidProgressionNode != null) {
                    Map<String, Map<String, Object>> raidProgressionMap = objectMapper.convertValue(
                            raidProgressionNode, new TypeReference<Map<String, Map<String, Object>>>() {
                            });

                    List<RaidProgression> raidProgressions = new ArrayList<>();
                    // Keep CURRENT_RAIDS order (not JSON map iteration order)
                    for (String raidKey : CURRENT_RAIDS) {
                        Map<String, Object> raidData = raidProgressionMap.get(raidKey);
                        if (raidData == null) {
                            continue;
                        }
                        RaidProgression raidProgression = new RaidProgression();
                        raidProgression.setRaidName(formatRaidName(raidKey));
                        raidProgression.setSummary(calculateBestProgression(raidData));
                        raidProgression.setCharacterInfo(info);
                        raidProgressions.add(raidProgression);
                    }
                    info.setRaidProgressions(raidProgressions);
                }
                sleepQuietly(requestDelayMs);
            }
        } catch (RestClientException | IOException e) {
            log.error("Failed to fetch Raider.IO for {} — {}", info.getName(), uri, e);
        }
        return partialData;
    }

    /**
     * Current-season overall M+ score from {@code mythic_plus_scores_by_season}.
     */
    @SuppressWarnings("unchecked")
    static void applyMythicPlusScore(RaiderIOData data, Map<String, Object> body) {
        if (data == null || body == null) {
            return;
        }
        Object seasonsNode = body.get("mythic_plus_scores_by_season");
        if (!(seasonsNode instanceof List<?> seasons) || seasons.isEmpty()) {
            return;
        }
        Object first = seasons.get(0);
        if (!(first instanceof Map)) {
            return;
        }
        Map<String, Object> season = (Map<String, Object>) first;
        Object scoresNode = season.get("scores");
        if (!(scoresNode instanceof Map)) {
            return;
        }
        Map<String, Object> scores = (Map<String, Object>) scoresNode;
        Object all = scores.get("all");
        if (all instanceof Number n) {
            double v = n.doubleValue();
            if (v > 0) {
                data.setMythicPlusScore(v);
            }
        } else if (all instanceof String s) {
            try {
                double v = Double.parseDouble(s.trim());
                if (v > 0) {
                    data.setMythicPlusScore(v);
                }
            } catch (NumberFormatException ignored) {
                // leave unset
            }
        }
    }

    /**
     * Fill CharacterInfo.itemLevel from RIO profile gear when LFG feed left it blank
     * (common for WoWProgress-only rows).
     */
    @SuppressWarnings("unchecked")
    private static void applyEquippedItemLevel(CharacterInfo info, Map<String, Object> body) {
        if (info.getItemLevel() != null && !info.getItemLevel().isBlank()) {
            return;
        }
        Object gearNode = body.get("gear");
        if (!(gearNode instanceof Map)) {
            return;
        }
        Map<String, Object> gear = (Map<String, Object>) gearNode;
        Object ilvl = gear.get("item_level_equipped");
        if (ilvl == null) {
            ilvl = gear.get("itemLevelEquipped");
        }
        if (ilvl instanceof Number && ((Number) ilvl).intValue() > 0) {
            info.setItemLevel(String.valueOf(((Number) ilvl).intValue()));
        } else if (ilvl instanceof String) {
            String s = ((String) ilvl).trim();
            if (!s.isEmpty() && !"0".equals(s)) {
                info.setItemLevel(s);
            }
        }
    }

    private String formatRaidName(String raidKey) {
        return RAID_NAME_MAP.getOrDefault(raidKey, raidKey);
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
