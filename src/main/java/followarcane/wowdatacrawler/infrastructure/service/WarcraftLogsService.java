package followarcane.wowdatacrawler.infrastructure.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import followarcane.wowdatacrawler.api.v1.responses.SuccessResponse;
import followarcane.wowdatacrawler.domain.model.BossRank;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.WarcraftLogsData;
import followarcane.wowdatacrawler.infrastructure.repository.WarcraftLogsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class WarcraftLogsService {

    private final WarcraftLogsRepository warcraftLogsRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${properties.warcraftlogs.clientId}")
    private String clientId;

    @Value("${properties.warcraftlogs.clientSecret}")
    private String clientSecret;

    @Value("${properties.warcraftlogs.tokenUrl}")
    private String authEndpoint;

    @Value("${properties.warcraftlogs.url}")
    private String apiEndpoint;

    /** Current raid zone id(s) for zoneRankings (WCL worldData.zones). */
    private static final int[] ZONE_IDS = {53};

    private static final String ZONE_DISPLAY_NAME = "The Venomous Abyss";

    public Optional<String> authenticate() {
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            log.warn("WarcraftLogs client credentials not configured");
            return Optional.empty();
        }

        String credentials = clientId + ":" + clientSecret;
        String base64Credentials = Base64.getEncoder().encodeToString(credentials.getBytes());

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Basic " + base64Credentials);
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");
        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<SuccessResponse> response = restTemplate.exchange(
                    authEndpoint, HttpMethod.POST, request, SuccessResponse.class);
            return Optional.ofNullable(response.getBody()).map(SuccessResponse::getAccessToken);
        } catch (Exception e) {
            log.error("Failed to authenticate with WarcraftLogs", e);
            return Optional.empty();
        }
    }

    public Optional<WarcraftLogsData> fetchCharacterData(String accessToken, CharacterInfo characterInfo) {
        String region = escapeGraphql(characterInfo.getRegion());
        String name = escapeGraphql(characterInfo.getName());
        String serverSlug = escapeGraphql(characterInfo.getRealm().replace(" ", "-"));

        StringBuilder queryString = new StringBuilder(
                "{ characterData { character(serverRegion: \\\"" + region
                        + "\\\", name: \\\"" + name
                        + "\\\", serverSlug: \\\"" + serverSlug + "\\\") { id name level guildRank server { name }");

        for (int zoneID : ZONE_IDS) {
            queryString.append(" zone").append(zoneID)
                    .append(": zoneRankings(byBracket: false, zoneID: ").append(zoneID).append(", metric: dps) ");
        }
        queryString.append("} } }");

        String requestBody = "{ \"query\": \"" + queryString + "\" }";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(apiEndpoint, HttpMethod.POST, request, String.class);
            log.debug("WCL response status={} bodyLength={}",
                    response.getStatusCode(),
                    response.getBody() != null ? response.getBody().length() : 0);

            if (response.getStatusCode() == HttpStatus.OK) {
                WarcraftLogsData wclData = parseWCLResponse(response.getBody(), characterInfo);
                return Optional.ofNullable(wclData);
            }
            log.warn("Failed to fetch character data: {}", response.getStatusCode());
            return Optional.empty();
        } catch (HttpServerErrorException e) {
            log.error("WCL server error: {}", e.getResponseBodyAsString());
            return Optional.empty();
        } catch (Exception e) {
            log.error("Failed to fetch character data from WarcraftLogs for {}", characterInfo.getName(), e);
            return Optional.empty();
        }
    }

    private static String escapeGraphql(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private WarcraftLogsData parseWCLResponse(String responseBody, CharacterInfo characterInfo) {
        try {
            JsonNode rootNode = objectMapper.readTree(responseBody);
            JsonNode characterNode = rootNode.path("data").path("characterData").path("character");
            if (characterNode.isMissingNode() || characterNode.isNull()) {
                log.debug("WCL character node missing for {}", characterInfo.getName());
                return null;
            }

            WarcraftLogsData wclData = new WarcraftLogsData();
            wclData.setZoneName(ZONE_DISPLAY_NAME);
            wclData.setMetric("dps");

            JsonNode zoneNode = characterNode.path("zone" + ZONE_IDS[0]);
            wclData.setDifficulty(zoneNode.path("difficulty").asText(null));
            if (zoneNode.has("bestPerformanceAverage") && !zoneNode.path("bestPerformanceAverage").isNull()) {
                wclData.setBestPerformanceAverage(zoneNode.path("bestPerformanceAverage").asDouble());
            }

            List<BossRank> bossRanks = new ArrayList<>();
            if (zoneNode.has("rankings")) {
                for (JsonNode ranking : zoneNode.path("rankings")) {
                    double rankPercent = ranking.path("rankPercent").asDouble(0);
                    // Skip empty ranks but continue scanning remaining bosses
                    if (rankPercent == 0) {
                        continue;
                    }
                    BossRank bossRank = new BossRank();
                    bossRank.setEncounterName(ranking.path("encounter").path("name").asText());
                    bossRank.setRankPercent(rankPercent);
                    bossRank.setCharacterInfo(characterInfo);
                    bossRanks.add(bossRank);
                }
            }
            characterInfo.setBossRanks(bossRanks);
            characterInfo.setWarcraftLogsData(wclData);
            return wclData;
        } catch (Exception e) {
            log.error("Failed to parse WCL response for {}", characterInfo.getName(), e);
            return null;
        }
    }

    public void saveAll(List<WarcraftLogsData> warcraftLogsDataList) {
        warcraftLogsRepository.saveAll(warcraftLogsDataList);
    }
}
