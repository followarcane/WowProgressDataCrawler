package followarcane.wowdatacrawler.infrastructure.service;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import followarcane.wowdatacrawler.domain.model.RaiderIOData;
import followarcane.wowdatacrawler.infrastructure.service.repoService.CharacterInfoService;
import followarcane.wowdatacrawler.infrastructure.service.version.VersionNotifierService;
import followarcane.wowdatacrawler.infrastructure.utils.Regions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class WowDataCrawlerService {

    private final CharacterInfoService characterInfoService;
    private final RaiderIOService raiderIOService;
    private final WarcraftLogsService warcraftLogsService;
    private final VersionNotifierService versionNotifier;
    private final RestTemplate restTemplate;

    private final AtomicBoolean crawlRunning = new AtomicBoolean(false);
    private volatile List<CharacterInfo> lastFetchedData = List.of();

    @Value("${properties.wowprogress.url}")
    private String wowProgressUrl;

    @Value("${properties.wowprogress.limit}")
    private Long wowProgressLimit;

    /** Delay between WowProgress character page requests (rate limit politeness). */
    @Value("${properties.wowprogress.character-delay-ms:500}")
    private long characterPageDelayMs;

    /**
     * fixedDelay: next run starts 5 minutes after previous crawl finishes (avoids overlap pile-up).
     */
    @Scheduled(fixedDelayString = "${properties.wowprogress.crawl-delay-ms:300000}")
    public void scheduleCrawl() {
        if (!crawlRunning.compareAndSet(false, true)) {
            log.warn("[LFG_CRAWL] Already running — skipping this tick");
            return;
        }
        try {
            runCrawl();
        } finally {
            crawlRunning.set(false);
        }
    }

    private void runCrawl() {
        try {
            List<CharacterInfo> list = crawlWowProgress(wowProgressUrl);
            log.info("[LFG_CRAWL] Fetched {} player(s) from WowProgress", list.size());

            if (list.isEmpty()) {
                versionNotifier.sendHealthCheck(false, 0, "WowProgress returned empty list");
                return;
            }

            if (isSameSnapshot(list, lastFetchedData)) {
                log.info("[LFG_CRAWL] Snapshot unchanged ({} player(s))", list.size());
                versionNotifier.sendHealthCheck(true, list.size(),
                        String.format("Data is up to date (%d player(s) checked)", list.size()));
                return;
            }

            // Enrich first — never wipe DB until we have a replaceable snapshot
            String warcraftLogsToken = warcraftLogsService.authenticate().orElse(null);
            if (warcraftLogsToken == null) {
                log.warn("[LFG_CRAWL] WarcraftLogs auth failed — continuing without WCL enrich");
            }

            int enriched = 0;
            for (CharacterInfo info : list) {
                try {
                    RaiderIOData data = raiderIOService.fetchRaiderIOData(info);
                    info.setRaiderIOData(data);

                    if (warcraftLogsToken != null) {
                        warcraftLogsService.fetchCharacterData(warcraftLogsToken, info);
                    }

                    Pair<String, String> commentaryAndLanguages = fetchCharacterCommentaryAndLanguages(info);
                    info.setCommentary(commentaryAndLanguages.getFirst());
                    info.setLanguages(commentaryAndLanguages.getSecond());
                    enriched++;
                } catch (Exception e) {
                    log.error("[LFG_CRAWL] Failed enrich for character: {}", info.getName(), e);
                }
            }

            if (enriched == 0) {
                String errorMsg = "Enrich failed for all characters — keeping previous DB snapshot";
                log.error("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, 0, errorMsg);
                return;
            }

            characterInfoService.replaceAll(list);
            lastFetchedData = List.copyOf(list);
            log.info("[LFG_CRAWL] Replaced DB with {} player(s) (enriched={})", list.size(), enriched);
            versionNotifier.sendHealthCheck(true, list.size(),
                    String.format("Successfully fetched and saved data for %d player(s)", list.size()));
        } catch (Exception e) {
            String errorMsg = "Crawl task failed: " + e.getMessage();
            log.error("[LFG_CRAWL] {}", errorMsg, e);
            versionNotifier.sendHealthCheck(false, 0, errorMsg);
        }
    }

    public List<CharacterInfo> crawlWowProgress(String url) {
        try {
            log.info("[LFG_CRAWL] Crawling WowProgress");

            String html = fetchPageContent(url);
            if (html == null) {
                String errorMsg = "Failed to get content from WowProgress";
                log.error("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, 0, errorMsg);
                return Collections.emptyList();
            }

            Document doc = Jsoup.parse(html);
            log.debug("[LFG_CRAWL] Page title={} htmlLength={}", doc.title(), html.length());

            if (html.contains("403 Forbidden") || html.contains("Access Denied")) {
                String errorMsg = "Access denied by WowProgress (403)";
                log.error("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, 0, errorMsg);
                return Collections.emptyList();
            }

            Elements rows = doc.select("table.rating > tbody > tr");
            log.debug("[LFG_CRAWL] Found {} table rows", rows.size());

            if (rows.isEmpty()) {
                String errorMsg = "No data found in WowProgress table";
                log.warn("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, 0, errorMsg);
                return Collections.emptyList();
            }

            return parseDocument(doc);
        } catch (Exception e) {
            String errorMsg = "Failed to crawl WowProgress: " + e.getMessage();
            log.error("[LFG_CRAWL] {}", errorMsg, e);
            versionNotifier.sendHealthCheck(false, 0, errorMsg);
            return Collections.emptyList();
        }
    }

    private CharacterInfo createCharacterInfoFromRow(Element row) {
        String characterName = row.select("td:nth-child(1) > a").text();
        String guildName = row.select("td:nth-child(2) > a").text();
        String regionFullName = row.select("td:nth-child(4) > nobr > a").text();
        String characterScore = row.select("td:nth-child(5)").text();

        if (characterName.isEmpty() || regionFullName.isEmpty()) {
            return null;
        }

        if (regionFullName.contains("OC")) {
            regionFullName = regionFullName.replace("OC", "US");
        }

        String[] splitRegion = regionFullName.split("-");
        if (splitRegion.length < 2) {
            return null;
        }
        String regionName = splitRegion[0].trim().split(" ")[0];
        Regions region = Regions.valueOf(regionName.toUpperCase());
        String realm = splitRegion[1].trim();

        return CharacterInfo.builder()
                .name(characterName)
                .guild(guildName)
                .region(region.name())
                .realm(realm)
                .ranking(characterScore)
                .source(LfgSource.WOWPROGRESS.name())
                .isRussian(regionFullName.contains("(RU)"))
                .build();
    }

    public Pair<String, String> fetchCharacterCommentaryAndLanguages(CharacterInfo characterInfo) {
        try {
            String encodedRealm = URLEncoder.encode(characterInfo.getRealm().replace(" ", "-"), StandardCharsets.UTF_8);
            String encodedName = URLEncoder.encode(characterInfo.getName(), StandardCharsets.UTF_8);
            String url = "https://www.wowprogress.com/character/" + characterInfo.getRegion() + "/" + encodedRealm + "/" + encodedName;

            sleepQuietly(characterPageDelayMs);

            String html = fetchPageContent(url);
            if (html == null) {
                return Pair.of("No Commentary Available", "No Languages Available");
            }

            Document doc = Jsoup.parse(html);

            Element commentaryElement = doc.select("div.charCommentary").first();
            Element languagesElement = doc.select("div.language:contains(Languages)").first();

            String commentary = (commentaryElement != null) ? convertHtmlToText(commentaryElement.html()) : "No Commentary Available";
            if (commentary.length() > 1997) {
                commentary = commentary.substring(0, 1997) + "..";
            }

            String languages = (languagesElement != null)
                    ? languagesElement.text().replace("Languages: ", "")
                    : "No Languages Available";

            return Pair.of(commentary, languages);
        } catch (Exception e) {
            log.error("[LFG_CRAWL] Commentary/languages failed for {}", characterInfo.getName(), e);
            return Pair.of("No Commentary Available", "No Languages Available");
        }
    }

    private String convertHtmlToText(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("<br>", "\n").replaceAll("<[^>]+>", "");
    }

    /** Snapshot equality: ordered name|realm|region keys (not only first row). */
    private boolean isSameSnapshot(List<CharacterInfo> current, List<CharacterInfo> previous) {
        if (previous == null || previous.isEmpty() || current.size() != previous.size()) {
            return false;
        }
        for (int i = 0; i < current.size(); i++) {
            if (!Objects.equals(snapshotKey(current.get(i)), snapshotKey(previous.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private static String snapshotKey(CharacterInfo c) {
        return c.getName() + "|" + c.getRealm() + "|" + c.getRegion();
    }

    private List<CharacterInfo> parseDocument(Document doc) {
        Elements rows = doc.select("table.rating > tbody > tr");
        return rows.stream()
                .limit(wowProgressLimit)
                .map(this::createCharacterInfoFromRow)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    private String fetchPageContent(String url) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");

            HttpEntity<String> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            return response.getBody();
        } catch (Exception e) {
            log.error("[LFG_CRAWL] Failed to fetch {}: {}", url, e.getMessage());
            return null;
        }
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
