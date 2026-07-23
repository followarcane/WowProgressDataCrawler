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
    private String wowProgressUrl;
    private String raiderIoUrl;
    private RaiderIODataResponse raiderIOData;
    private List<RaidProgressionResponse> raidProgressions;
    private WarcraftLogsDataResponse warcraftLogsData;
    private List<BossRankResponse> bossRanks;
}