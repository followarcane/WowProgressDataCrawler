package followarcane.wowdatacrawler.domain.converter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import followarcane.wowdatacrawler.api.v1.responses.*;
import followarcane.wowdatacrawler.domain.model.*;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgSourceSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@Slf4j
public class ResponseConverter {

    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final ObjectMapper SCHEDULE_MAPPER = new ObjectMapper();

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
                .scheduleDays(localScheduleDays(characterInfo))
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

    /**
     * Raider.IO sends (and we store) schedule days and minutes in UTC, while the listing is labelled
     * with the player's timezone. Convert both the weekday and the clock time to that timezone.
     */
    private static List<RaidScheduleDayResponse> localScheduleDays(CharacterInfo info) {
        String json = info.getScheduleDays();
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            List<RaidScheduleDayResponse> utcDays =
                    SCHEDULE_MAPPER.readValue(json, new TypeReference<List<RaidScheduleDayResponse>>() {});
            Instant at = info.getLastSeenAt() != null ? info.getLastSeenAt() : Instant.now();
            int offset = ZoneId.of(String.valueOf(info.getScheduleTimezone()).trim())
                    .getRules().getOffset(at).getTotalSeconds() / 60;

            Set<Integer> daysWithHours = utcDays.stream()
                    .filter(ResponseConverter::hasHours)
                    .map(RaidScheduleDayResponse::getDayOfWeek)
                    .collect(Collectors.toSet());

            return utcDays.stream()
                    .filter(d -> d.getDayOfWeek() != null)
                    // Raider.IO can add an empty leftover window next to the real one
                    .filter(d -> hasHours(d) || !daysWithHours.contains(d.getDayOfWeek()))
                    .map(d -> toLocal(d, offset))
                    .sorted(Comparator.comparing(RaidScheduleDayResponse::getDayOfWeek))
                    .collect(Collectors.toList());
        } catch (JsonProcessingException | DateTimeException e) {
            log.warn("[LFG_SCHEDULE] Cannot read schedule for {}-{} tz={}: {}",
                    info.getName(), info.getRealm(), info.getScheduleTimezone(), e.getMessage());
            return null;
        }
    }

    /** Equal start and end means "this day, no specific hours". */
    private static boolean hasHours(RaidScheduleDayResponse d) {
        return d.getStartMinutes() != null && d.getEndMinutes() != null
                && !d.getStartMinutes().equals(d.getEndMinutes());
    }

    private static RaidScheduleDayResponse toLocal(RaidScheduleDayResponse utc, int offsetMinutes) {
        int start = (utc.getStartMinutes() != null ? utc.getStartMinutes() : 0) + offsetMinutes;
        // Without any clock time there is nothing to shift the weekday by
        int dayShift = utc.getStartMinutes() != null ? Math.floorDiv(start, MINUTES_PER_DAY) : 0;
        boolean hours = hasHours(utc);
        return RaidScheduleDayResponse.builder()
                .dayOfWeek(Math.floorMod(utc.getDayOfWeek() + dayShift, 7))
                .startMinutes(hours ? Math.floorMod(start, MINUTES_PER_DAY) : null)
                .endMinutes(hours ? Math.floorMod(utc.getEndMinutes() + offsetMinutes, MINUTES_PER_DAY) : null)
                .optional(utc.getOptional())
                .build();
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
