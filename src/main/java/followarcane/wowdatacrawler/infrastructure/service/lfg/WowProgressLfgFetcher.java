package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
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
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class WowProgressLfgFetcher implements LfgFetcher {

    private final RestTemplate restTemplate;

    @Value("${properties.wowprogress.url}")
    private String wowProgressUrl;

    @Value("${properties.wowprogress.limit}")
    private Long wowProgressLimit;

    @Value("${properties.wowprogress.character-delay-ms:500}")
    private long characterPageDelayMs;

    @Value("${lfg.sources.wowprogress.enabled:true}")
    private boolean enabled;

    @Override
    public LfgSource source() {
        return LfgSource.WOWPROGRESS;
    }

    @Override
    public LfgFetchResult fetch() {
        if (!enabled) {
            log.info("[LFG_CRAWL] source=WOWPROGRESS disabled");
            return LfgFetchResult.disabled(LfgSource.WOWPROGRESS);
        }
        try {
            List<CharacterInfo> list = crawlList(wowProgressUrl);
            if (list.isEmpty()) {
                return LfgFetchResult.fail(LfgSource.WOWPROGRESS, "WowProgress returned empty list");
            }
            log.info("[LFG_CRAWL] source=WOWPROGRESS fetched={}", list.size());
            return LfgFetchResult.ok(LfgSource.WOWPROGRESS, list);
        } catch (Exception e) {
            log.error("[LFG_CRAWL] source=WOWPROGRESS failed: {}", e.getMessage(), e);
            return LfgFetchResult.fail(LfgSource.WOWPROGRESS, e.getMessage());
        }
    }

    public List<CharacterInfo> crawlList(String url) {
        String html = fetchPageContent(url);
        if (html == null) {
            log.error("[LFG_CRAWL] source=WOWPROGRESS failed to get content");
            return Collections.emptyList();
        }

        Document doc = Jsoup.parse(html);
        if (html.contains("403 Forbidden") || html.contains("Access Denied")) {
            log.error("[LFG_CRAWL] source=WOWPROGRESS access denied (403)");
            return Collections.emptyList();
        }

        Elements rows = doc.select("table.rating > tbody > tr");
        if (rows.isEmpty()) {
            log.warn("[LFG_CRAWL] source=WOWPROGRESS no table rows");
            return Collections.emptyList();
        }

        return rows.stream()
                .limit(wowProgressLimit)
                .map(this::createCharacterInfoFromRow)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    public Pair<String, String> fetchCharacterCommentaryAndLanguages(CharacterInfo characterInfo) {
        try {
            String url = LfgSourceSupport.wowProgressUrl(
                    characterInfo.getRegion(), characterInfo.getRealm(), characterInfo.getName());
            if (url == null) {
                return Pair.of("No Commentary Available", "No Languages Available");
            }

            sleepQuietly(characterPageDelayMs);

            String html = fetchPageContent(url);
            if (html == null) {
                return Pair.of("No Commentary Available", "No Languages Available");
            }

            Document doc = Jsoup.parse(html);
            Element commentaryElement = doc.select("div.charCommentary").first();
            Element languagesElement = doc.select("div.language:contains(Languages)").first();
            if (languagesElement == null) {
                languagesElement = doc.select("div.language").first();
            }

            String commentary = (commentaryElement != null)
                    ? convertHtmlToText(commentaryElement.html())
                    : "No Commentary Available";
            if (commentary.length() > 1997) {
                commentary = commentary.substring(0, 1997) + "..";
            }

            String languages = "No Languages Available";
            if (languagesElement != null) {
                String raw = languagesElement.text().replaceAll("(?i)^\\s*Languages:\\s*", "").trim();
                if (!raw.isEmpty()) {
                    String[] parts = raw.split("[,;/|]");
                    String mapped = LfgLanguageMapper.toDisplayCsv(
                            LfgLanguageMapper.collectNonBlank(parts));
                    languages = (mapped != null && !mapped.isBlank()) ? mapped : raw;
                }
            }

            return Pair.of(commentary, languages);
        } catch (Exception e) {
            log.error("[LFG_CRAWL] source=WOWPROGRESS commentary failed for {}", characterInfo.getName(), e);
            return Pair.of("No Commentary Available", "No Languages Available");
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

        CharacterInfo info = CharacterInfo.builder()
                .name(characterName)
                .guild(guildName)
                .region(region.name())
                .realm(realm)
                .ranking(characterScore)
                .lfgOpenedAt(extractOpenedAt(row))
                .isRussian(regionFullName.contains("(RU)"))
                .build();
        LfgSourceSupport.applySources(info, LfgSource.WOWPROGRESS);
        return info;
    }

    private Instant extractOpenedAt(Element row) {
        // Prefer explicit title/datetime attributes (WP often puts absolute time in title)
        for (Element el : row.select("[title], time[datetime]")) {
            String datetime = el.hasAttr("datetime") ? el.attr("datetime") : null;
            Instant fromDt = LfgOpenedAtParser.parseFlexible(datetime);
            if (fromDt != null) {
                return fromDt;
            }
            Instant fromTitle = LfgOpenedAtParser.parseFlexible(el.attr("title"));
            if (fromTitle != null) {
                return fromTitle;
            }
            Instant fromText = LfgOpenedAtParser.parseRelative(el.text());
            if (fromText != null) {
                return fromText;
            }
        }
        Instant fromRow = LfgOpenedAtParser.parseRelative(row.text());
        if (fromRow != null) {
            return fromRow;
        }
        // Last cells sometimes hold "2 hours ago"
        Elements tds = row.select("td");
        for (int i = tds.size() - 1; i >= 0; i--) {
            Instant parsed = LfgOpenedAtParser.parseRelative(tds.get(i).text());
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }

    private String convertHtmlToText(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("<br>", "\n").replaceAll("<[^>]+>", "");
    }

    private String fetchPageContent(String url) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
            HttpEntity<String> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            return response.getBody();
        } catch (Exception e) {
            log.error("[LFG_CRAWL] source=WOWPROGRESS fetch failed {}: {}", url, e.getMessage());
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
