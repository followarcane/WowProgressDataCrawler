package followarcane.wowdatacrawler.infrastructure.service.lfg;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WowProgressRaidsPerWeekParseTest {

    @Test
    void parsesRanges() {
        assertArrayEquals(new int[]{1, 2}, WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week: 1 - 2"));
        assertArrayEquals(new int[]{2, 3}, WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week: 2 - 3"));
        assertArrayEquals(new int[]{2, 3}, WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week: 2-3"));
        assertArrayEquals(new int[]{3, 3}, WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week: 3"));
    }

    @Test
    void unknownIsNull() {
        assertNull(WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week: unknown"));
        assertNull(WowProgressLfgFetcher.parseRaidsPerWeek("Raids per week:"));
        assertNull(WowProgressLfgFetcher.parseRaidsPerWeek("Languages: German"));
    }
}
