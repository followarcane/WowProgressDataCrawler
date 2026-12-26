package followarcane.wowdatacrawler.domain.converter;

import followarcane.wowdatacrawler.api.v1.responses.RaidScheduleDayResponse;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResponseConverterScheduleTest {

    private static final Instant WINTER = Instant.parse("2026-12-26T12:00:00Z");
    private static final Instant SUMMER = Instant.parse("2026-07-31T12:00:00Z");

    @Test
    void usEveningRaidMovesToPreviousLocalDay() {
        // Raider.IO sends Wed/Fri 00:00-03:00 UTC for a Tue/Thu 19:00-22:00 Eastern raider
        List<RaidScheduleDayResponse> days = convert("America/Detroit", WINTER,
                day(3, 0, 180) + "," + day(5, 0, 180));

        assertEquals(List.of(slot(2, 1140, 1320), slot(4, 1140, 1320)), days);
    }

    @Test
    void sundayUtcWrapsToSaturdayLocal() {
        assertEquals(List.of(slot(6, 1140, 1320)),
                convert("America/Detroit", WINTER, day(0, 0, 180)));
    }

    @Test
    void positiveOffsetCanMoveToNextLocalDay() {
        // Sat 15:30-18:00 UTC = Sun 01:30-04:00 in Brisbane (+10)
        assertEquals(List.of(slot(0, 90, 240)),
                convert("Australia/Brisbane", WINTER, day(6, 930, 1080)));
    }

    @Test
    void usesOffsetInEffectWhenListingWasSeen() {
        assertEquals(List.of(slot(1, 1200, 1380)),
                convert("Europe/Berlin", WINTER, day(1, 1140, 1320)));
        assertEquals(List.of(slot(1, 1260, 0)),
                convert("Europe/Berlin", SUMMER, day(1, 1140, 1320)));
    }

    @Test
    void zeroLengthWindowKeepsDayWithoutTimes() {
        assertEquals(List.of(slot(0, null, null)),
                convert("Europe/London", WINTER, day(0, 0, 0)));
    }

    @Test
    void zeroLengthLeftoverIsDroppedWhenDayHasRealWindow() {
        assertEquals(List.of(slot(1, 1080, 1425)),
                convert("Australia/Brisbane", WINTER, day(1, 480, 825) + "," + day(1, 840, 840)));
    }

    @Test
    void unknownTimezoneIsNotPresentedAsLocalTime() {
        assertNull(convert("Not/AZone", WINTER, day(1, 0, 180)));
        assertNull(convert(null, WINTER, day(1, 0, 180)));
    }

    @Test
    void missingScheduleStaysNull() {
        CharacterInfo info = CharacterInfo.builder().name("A").region("US").realm("Illidan").build();
        assertNull(ResponseConverter.convert(info).getScheduleDays());
    }

    private static List<RaidScheduleDayResponse> convert(String timezone, Instant seenAt, String days) {
        CharacterInfo info = CharacterInfo.builder()
                .name("A").region("US").realm("Illidan")
                .scheduleTimezone(timezone)
                .scheduleDays("[" + days + "]")
                .lastSeenAt(seenAt)
                .build();
        return ResponseConverter.convert(info).getScheduleDays();
    }

    /** Same shape RaiderIoLfgFetcher stores in schedule_days. */
    private static String day(int dayOfWeek, int start, int end) {
        return String.format("{\"dayOfWeek\":%d,\"startMinutes\":%d,\"endMinutes\":%d,\"optional\":false}",
                dayOfWeek, start, end);
    }

    private static RaidScheduleDayResponse slot(int dayOfWeek, Integer start, Integer end) {
        return RaidScheduleDayResponse.builder()
                .dayOfWeek(dayOfWeek).startMinutes(start).endMinutes(end).optional(false).build();
    }
}
