package followarcane.wowdatacrawler.api.v1.responses;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class CharacterInfoResponse {
    private String name;
    private String guild;
    private String region;
    private String realm;
    private String iLevel;
    private String commentary;
    private String languages;
    /** Primary LFG discovery source: WOWPROGRESS | RAIDERIO */
    private String source;
    /** All discovery sources for this character (deduped). */
    private List<String> sources;
    /** ISO-8601 when LFG was opened / first seen. */
    private String lfgOpenedAt;
    /** True while currently on Looking-for-Guild feeds. */
    private Boolean lfgActive;
    /** ISO-8601 last crawl sighting on an LFG feed. */
    private String lastSeenAt;
    /** ISO-8601 when left LFG (null while active). */
    private String lfgClosedAt;
    /** IANA timezone from Raider.IO (null for WoWProgress-only). */
    private String scheduleTimezone;
    /** Raider.IO schedule type: any, custom, etc. */
    private String scheduleType;
    /** Structured raid nights from Raider.IO; null/empty when unknown. */
    private List<RaidScheduleDayResponse> scheduleDays;
    private Integer commitmentDaysMin;
    private Integer commitmentDaysMax;
    private Integer commitmentHoursMin;
    private Integer commitmentHoursMax;
    private String wowProgressUrl;
    private String raiderIoUrl;
    private RaiderIODataResponse raiderIOData;
    private List<RaidProgressionResponse> raidProgressions;
    private WarcraftLogsDataResponse warcraftLogsData;
    private List<BossRankResponse> bossRanks;
}