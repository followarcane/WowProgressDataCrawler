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
    /** LFG discovery source: WOWPROGRESS | RAIDERIO */
    private String source;
    private RaiderIODataResponse raiderIOData;
    private List<RaidProgressionResponse> raidProgressions;
    private WarcraftLogsDataResponse warcraftLogsData;
    private List<BossRankResponse> bossRanks;
}