package followarcane.wowdatacrawler.infrastructure.service;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import followarcane.wowdatacrawler.domain.model.RaiderIOData;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgFetchResult;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgFetcher;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgMergeService;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgSourceSupport;
import followarcane.wowdatacrawler.infrastructure.service.lfg.WowProgressLfgFetcher;
import followarcane.wowdatacrawler.infrastructure.service.lfg.WowProgressPageEnrich;
import followarcane.wowdatacrawler.infrastructure.service.repoService.CharacterInfoService;
import followarcane.wowdatacrawler.infrastructure.service.version.VersionNotifierService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
public class WowDataCrawlerService {

    private final CharacterInfoService characterInfoService;
    private final RaiderIOService raiderIOService;
    private final WarcraftLogsService warcraftLogsService;
    private final VersionNotifierService versionNotifier;
    private final List<LfgFetcher> lfgFetchers;
    private final WowProgressLfgFetcher wowProgressLfgFetcher;
    private final LfgMergeService lfgMergeService;

    private final AtomicBoolean crawlRunning = new AtomicBoolean(false);
    private volatile List<CharacterInfo> lastFetchedData = List.of();

    /**
     * fixedDelay: next run starts after previous crawl finishes (avoids overlap pile-up).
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
            Map<LfgSource, LfgFetchResult> results = new EnumMap<>(LfgSource.class);
            for (LfgFetcher fetcher : lfgFetchers) {
                results.put(fetcher.source(), fetcher.fetch());
            }

            LfgFetchResult wpResult = results.getOrDefault(
                    LfgSource.WOWPROGRESS, LfgFetchResult.disabled(LfgSource.WOWPROGRESS));
            LfgFetchResult rioResult = results.getOrDefault(
                    LfgSource.RAIDERIO, LfgFetchResult.disabled(LfgSource.RAIDERIO));

            boolean wpOk = wpResult.isSuccess();
            boolean rioOk = rioResult.isSuccess();

            if (!wpOk && !rioOk) {
                String errorMsg = String.format(
                        "All LFG sources failed (WP=%s, RIO=%s)",
                        wpResult.getErrorMessage(), rioResult.getErrorMessage());
                log.error("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, errorMsg);
                return;
            }

            List<CharacterInfo> existing = characterInfoService.getAllCharacterInfos();

            List<CharacterInfo> wpPart = resolveSourcePart(wpResult, existing, LfgSource.WOWPROGRESS);
            List<CharacterInfo> rioPart = resolveSourcePart(rioResult, existing, LfgSource.RAIDERIO);

            if (!wpOk && !"disabled".equals(wpResult.getErrorMessage())) {
                log.warn("[LFG_CRAWL] source=WOWPROGRESS unavailable — keeping {} existing row(s)", wpPart.size());
            }
            if (!rioOk && !"disabled".equals(rioResult.getErrorMessage())) {
                log.warn("[LFG_CRAWL] source=RAIDERIO unavailable — keeping {} existing row(s)", rioPart.size());
            }

            List<CharacterInfo> list = lfgMergeService.merge(wpPart, rioPart);
            LfgSourceSupport.preserveOpenedAt(list, existing);
            log.info("[LFG_CRAWL] Merged snapshot size={} (wpOk={}, rioOk={})", list.size(), wpOk, rioOk);

            if (list.isEmpty()) {
                versionNotifier.sendHealthCheck(false, "Merged LFG list empty");
                return;
            }

            String healthBody = formatCrawlHealth(list, wpPart.size(), rioPart.size(), wpOk, rioOk);

            if (isSameSnapshot(list, lastFetchedData)) {
                log.info("[LFG_CRAWL] Snapshot unchanged ({} player(s))", list.size());
                versionNotifier.sendHealthCheck(true, healthBody + "\n_Snapshot unchanged — no DB replace._");
                return;
            }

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

                    if (LfgSourceSupport.hasSource(info, LfgSource.WOWPROGRESS)) {
                        WowProgressPageEnrich page =
                                wowProgressLfgFetcher.fetchCharacterPageEnrich(info);
                        applyWowProgressEnrich(info, page);
                    }
                    ensureLanguageOrDefaultEnglish(info);
                    enriched++;
                } catch (Exception e) {
                    log.error("[LFG_CRAWL] Failed enrich for character: {}", info.getName(), e);
                }
            }

            if (enriched == 0) {
                String errorMsg = "Enrich failed for all characters — keeping previous DB snapshot";
                log.error("[LFG_CRAWL] {}", errorMsg);
                versionNotifier.sendHealthCheck(false, errorMsg);
                return;
            }

            characterInfoService.upsertActiveSnapshot(list);
            lastFetchedData = List.copyOf(list);
            log.info("[LFG_CRAWL] Upserted DB with {} active player(s) (enriched={}, wpOk={}, rioOk={})",
                    list.size(), enriched, wpOk, rioOk);
            versionNotifier.sendHealthCheck(true, healthBody + "\nEnriched: **" + enriched + "**");
        } catch (Exception e) {
            String errorMsg = "Crawl task failed: " + e.getMessage();
            log.error("[LFG_CRAWL] {}", errorMsg, e);
            versionNotifier.sendHealthCheck(false, errorMsg);
        }
    }

    /**
     * Discord health embed body: merged total + per-source breakdown.
     */
    static String formatCrawlHealth(
            List<CharacterInfo> merged, int wpFetched, int rioFetched, boolean wpOk, boolean rioOk) {
        int wpOnly = 0;
        int rioOnly = 0;
        int both = 0;
        for (CharacterInfo c : merged) {
            boolean wp = LfgSourceSupport.hasSource(c, LfgSource.WOWPROGRESS);
            boolean rio = LfgSourceSupport.hasSource(c, LfgSource.RAIDERIO);
            if (wp && rio) {
                both++;
            } else if (wp) {
                wpOnly++;
            } else if (rio) {
                rioOnly++;
            }
        }
        return String.format(
                "Total **%d** (merged)%n"
                        + "• WoWProgress fetch: **%d** (%s)%n"
                        + "• Raider.IO fetch: **%d** (%s)%n"
                        + "• WP only / RIO only / Both: **%d** / **%d** / **%d**",
                merged.size(),
                wpFetched, wpOk ? "ok" : "fallback",
                rioFetched, rioOk ? "ok" : "fallback",
                wpOnly, rioOnly, both);
    }

    private List<CharacterInfo> resolveSourcePart(
            LfgFetchResult result, List<CharacterInfo> existing, LfgSource source) {
        if (result.isSuccess()) {
            return result.getCharacters();
        }
        if ("disabled".equals(result.getErrorMessage())) {
            return List.of();
        }
        return lfgMergeService.fallbackFromExisting(existing, source);
    }

    /** Snapshot equality: ordered name|realm|region|sources keys. */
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
        String sources = c.getSources() != null ? c.getSources() : c.getSource();
        return c.getName() + "|" + c.getRealm() + "|" + c.getRegion() + "|" + sources;
    }

    /**
     * WP page enrich must not wipe RIO languages/commentary with placeholders
     * when the WP character page has no Languages block.
     * Raids-per-week fills commitment days only when RIO did not already set them.
     */
    private static void applyWowProgressEnrich(CharacterInfo info, WowProgressPageEnrich scraped) {
        String wpCommentary = scraped.commentary();
        String wpLanguages = scraped.languages();

        boolean wpCommentaryUseful = wpCommentary != null
                && !wpCommentary.isBlank()
                && !"No Commentary Available".equalsIgnoreCase(wpCommentary.trim());
        boolean existingCommentaryUseful = info.getCommentary() != null
                && !info.getCommentary().isBlank()
                && !"No Commentary Available".equalsIgnoreCase(info.getCommentary().trim());

        if (wpCommentaryUseful) {
            info.setCommentary(wpCommentary);
        } else if (!existingCommentaryUseful) {
            info.setCommentary(wpCommentary != null ? wpCommentary : "No Commentary Available");
        }

        boolean wpLangUseful = !LfgSourceSupport.isMissingLanguage(wpLanguages);
        boolean existingLangUseful = !LfgSourceSupport.isMissingLanguage(info.getLanguages());

        if (wpLangUseful) {
            info.setLanguages(wpLanguages);
        } else if (!existingLangUseful) {
            info.setLanguages(wpLanguages != null ? wpLanguages : "No Languages Available");
        }
        // else: keep existing RIO (or prior) languages

        if (scraped.raidsPerWeekMin() != null && info.getCommitmentDaysMin() == null) {
            info.setCommitmentDaysMin(scraped.raidsPerWeekMin());
        }
        if (scraped.raidsPerWeekMax() != null && info.getCommitmentDaysMax() == null) {
            info.setCommitmentDaysMax(scraped.raidsPerWeekMax());
        }
    }

    /**
     * Last resort: never leave the feed without a language.
     * Track via {@code [LFG_LANG_FALLBACK]} — if this spikes, WP scrape / RIO profile is broken.
     */
    private void ensureLanguageOrDefaultEnglish(CharacterInfo info) {
        if (!LfgSourceSupport.isMissingLanguage(info.getLanguages())) {
            return;
        }
        log.warn(
                "[LFG_LANG_FALLBACK] name={} realm={} region={} sources={} priorLang={} — defaulting to English",
                info.getName(),
                info.getRealm(),
                info.getRegion(),
                info.getSources() != null ? info.getSources() : info.getSource(),
                info.getLanguages());
        info.setLanguages("English");
    }
}
