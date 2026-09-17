package followarcane.wowdatacrawler.domain.converter;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import followarcane.wowdatacrawler.api.v1.responses.*;
import followarcane.wowdatacrawler.domain.model.*;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgSourceSupport;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Component
public class ResponseConverter {

    public List<CharacterInfoResponse> convert(List<CharacterInfo> listCharacterInfo) {
        return listCharacterInfo.stream()
                .map(ResponseConverter::convert)
                .collect(Collectors.toList());
    }

    public static CharacterInfoResponse convert(CharacterInfo characterInfo) {
        RaiderIOData raiderIOData = characterInfo.getRaiderIOData();
        RaiderIODataResponse raiderIODataResponse = null;
        if (raiderIOData != null) {
            raiderIODataResponse = convert(raiderIOData);
        }

        List<RaidProgressionResponse> raidProgressions = null;
        if (characterInfo.getRaidProgressions() != null) {
            raidProgressions = characterInfo.getRaidProgressions().stream()
                    .map(ResponseConverter::convert)
                    .collect(Collectors.toList());
        }

        List<BossRankResponse> bossRanks = null;
        if (characterInfo.getBossRanks() != null) {
            bossRanks = characterInfo.getBossRanks().stream()
                    .map(ResponseConverter::convert)
                    .collect(Collectors.toList());
        }

        WarcraftLogsDataResponse warcraftLogsDataResponse = null;
        if (characterInfo.getWarcraftLogsData() != null) {
            warcraftLogsDataResponse = convert(characterInfo.getWarcraftLogsData());
        }

        String primarySource = characterInfo.getSource() != null
                ? characterInfo.getSource()
                : LfgSource.WOWPROGRESS.name();
        List<String> sources = LfgSourceSupport.parseSources(characterInfo.getSources());
        if (sources.isEmpty()) {
            sources = List.of(primarySource);
        }

        return CharacterInfoResponse.builder()
                .name(characterInfo.getName())
                .guild(Objects.isNull(characterInfo.getGuild()) ? "No Guild" : characterInfo.getGuild())
                .region(characterInfo.getRegion())
                .realm(characterInfo.getRealm())
                .iLevel(resolveItemLevel(characterInfo))
                .raiderIOData(raiderIODataResponse)
                .raidProgressions(raidProgressions)
                .commentary(characterInfo.getCommentary())
                .languages(characterInfo.getLanguages())
                .source(primarySource)
                .sources(sources)
                .lfgOpenedAt(characterInfo.getLfgOpenedAt() != null
                        ? characterInfo.getLfgOpenedAt().toString()
                        : null)
                .lfgActive(characterInfo.isLfgActive())
                .lastSeenAt(characterInfo.getLastSeenAt() != null
                        ? characterInfo.getLastSeenAt().toString()
                        : null)
                .lfgClosedAt(characterInfo.getLfgClosedAt() != null
                        ? characterInfo.getLfgClosedAt().toString()
                        : null)
                .scheduleTimezone(characterInfo.getScheduleTimezone())
                .scheduleType(characterInfo.getScheduleType())
                .scheduleDays(parseScheduleDays(characterInfo.getScheduleDays()))
                .commitmentDaysMin(characterInfo.getCommitmentDaysMin())
                .commitmentDaysMax(characterInfo.getCommitmentDaysMax())
                .commitmentHoursMin(characterInfo.getCommitmentHoursMin())
                .commitmentHoursMax(characterInfo.getCommitmentHoursMax())
                .wowProgressUrl(LfgSourceSupport.wowProgressUrl(
                        characterInfo.getRegion(), characterInfo.getRealm(), characterInfo.getName()))
                .raiderIoUrl(LfgSourceSupport.raiderIoUrl(
                        characterInfo.getRegion(), characterInfo.getRealm(), characterInfo.getName()))
                .bossRanks(bossRanks)
                .warcraftLogsData(warcraftLogsDataResponse)
                .build();
    }

    private static List<RaidScheduleDayResponse> parseScheduleDays(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            ObjectMapper mapper = new ObjectMapper();
            return mapper.readValue(json, new TypeReference<List<RaidScheduleDayResponse>>() {});
        } catch (Exception e) {
            return null;
        }
    }

    /** Prefer dedicated itemLevel; fall back to ranking only when it looks like equipped ilvl. */
    private static String resolveItemLevel(CharacterInfo characterInfo) {
        if (characterInfo.getItemLevel() != null && !characterInfo.getItemLevel().isBlank()) {
            return characterInfo.getItemLevel().trim();
        }
        String ranking = characterInfo.getRanking();
        if (ranking == null || ranking.isBlank()) {
            return "";
        }
        try {
            int n = Integer.parseInt(ranking.trim().replaceAll("[^0-9].*$", ""));
            if (n >= 400 && n <= 1000) {
                return String.valueOf(n);
            }
        } catch (NumberFormatException ignored) {
            // WP score or non-numeric — not an item level
        }
        return "";
    }

    public static RaiderIODataResponse convert(RaiderIOData raiderIOData) {
        return RaiderIODataResponse.builder()
                .classType(raiderIOData.getCharacterClass())
                .race(raiderIOData.getRace())
                .faction(raiderIOData.getFaction())
                .gender(raiderIOData.getGender())
                .thumbnailUrl(raiderIOData.getThumbnailUrl())
                .activeSpecRole(raiderIOData.getActiveSpecRole())
                .achievementPoints(String.valueOf(raiderIOData.getAchievementPoints()))
                .activeSpecName(raiderIOData.getActiveSpecName())
                .mythicPlusScore(raiderIOData.getMythicPlusScore())
                .build();
    }

    public static RaidProgressionResponse convert(RaidProgression raidProgression) {
        return RaidProgressionResponse.builder()
                .raidName(raidProgression.getRaidName())
                .summary(raidProgression.getSummary())
                .build();
    }

    public static BossRankResponse convert(BossRank bossRank) {
        return BossRankResponse.builder()
                .encounterName(bossRank.getEncounterName())
                .rankPercent(bossRank.getRankPercent())
                .build();
    }

    public static WarcraftLogsDataResponse convert(WarcraftLogsData warcraftLogsData) {
        return WarcraftLogsDataResponse.builder()
                .zoneName(warcraftLogsData.getZoneName())
                .metric(warcraftLogsData.getMetric())
                .difficulty(warcraftLogsData.getDifficulty())
                .bestPerformanceAverage(warcraftLogsData.getBestPerformanceAverage())
                .availableDifficulties(parseAvailableDifficulties(warcraftLogsData.getAvailableDifficulties()))
                .build();
    }

    private static List<Integer> parseAvailableDifficulties(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        List<Integer> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                out.add(Integer.parseInt(t));
            } catch (NumberFormatException ignored) {
                // skip junk
            }
        }
        return out.isEmpty() ? null : out;
    }

    public UserResponse convertUser(User user) {
        return UserResponse.builder()
                .username(user.getUsername())
                .email(user.getEmail())
                .role(user.getRole())
                .build();
    }

    public List<UserResponse> convertUser(List<User> listUser) {
        return listUser.stream()
                .map(ResponseConverter::convert)
                .collect(Collectors.toList());
    }

    public static UserResponse convert(User user) {
        return UserResponse.builder()
                .username(user.getUsername())
                .email(user.getEmail())
                .role(user.getRole())
                .build();
    }
}
