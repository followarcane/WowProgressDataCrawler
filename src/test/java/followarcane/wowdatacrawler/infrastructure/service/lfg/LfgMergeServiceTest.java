package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LfgMergeServiceTest {

    private final LfgMergeService mergeService = new LfgMergeService();

    @Test
    void mergeDedupesByRegionRealmNameAndUnionsSources() {
        CharacterInfo wp = CharacterInfo.builder()
                .name("Alice")
                .region("EU")
                .realm("Kazzak")
                .ranking("700")
                .commentary("wp note")
                .build();
        LfgSourceSupport.applySources(wp, LfgSource.WOWPROGRESS);

        CharacterInfo rio = CharacterInfo.builder()
                .name("alice")
                .region("eu")
                .realm("kazzak")
                .ranking("695")
                .commentary("rio caption")
                .languages("en")
                .scheduleTimezone("Europe/Istanbul")
                .scheduleType("custom")
                .scheduleDays("[{\"dayOfWeek\":1,\"startMinutes\":1140,\"endMinutes\":1380,\"optional\":false}]")
                .commitmentDaysMin(2)
                .commitmentDaysMax(3)
                .commitmentHoursMin(4)
                .commitmentHoursMax(6)
                .build();
        LfgSourceSupport.applySources(rio, LfgSource.RAIDERIO);

        CharacterInfo rioOnly = CharacterInfo.builder()
                .name("Bob")
                .region("US")
                .realm("Illidan")
                .build();
        LfgSourceSupport.applySources(rioOnly, LfgSource.RAIDERIO);

        List<CharacterInfo> merged = mergeService.merge(List.of(wp), List.of(rio, rioOnly));
        assertEquals(2, merged.size());

        CharacterInfo alice = merged.stream().filter(c -> "Alice".equals(c.getName())).findFirst().orElseThrow();
        assertEquals(LfgSource.WOWPROGRESS.name(), alice.getSource());
        assertTrue(alice.getSources().contains("WOWPROGRESS"));
        assertTrue(alice.getSources().contains("RAIDERIO"));
        assertEquals("wp note", alice.getCommentary());
        assertEquals("700", alice.getRanking());
        assertEquals("Europe/Istanbul", alice.getScheduleTimezone());
        assertEquals("custom", alice.getScheduleType());
        assertTrue(alice.getScheduleDays().contains("\"dayOfWeek\":1"));
        assertEquals(2, alice.getCommitmentDaysMin());
        assertEquals(3, alice.getCommitmentDaysMax());
        assertEquals(4, alice.getCommitmentHoursMin());
        assertEquals(6, alice.getCommitmentHoursMax());
    }

    @Test
    void urlBuildersProduceExpectedPaths() {
        assertEquals(
                "https://www.wowprogress.com/character/eu/Tarren-Mill/Camsu",
                LfgSourceSupport.wowProgressUrl("EU", "Tarren Mill", "Camsu"));
        assertEquals(
                "https://raider.io/characters/eu/tarren-mill/Camsu",
                LfgSourceSupport.raiderIoUrl("EU", "Tarren Mill", "Camsu"));
        assertEquals(
                "https://raider.io/characters/us/zuljin/Myixi",
                LfgSourceSupport.raiderIoUrl("US", "Zul'jin", "Myixi"));
        assertEquals("zuljin", LfgSourceSupport.raiderIoRealmSlug("Zul'jin"));
    }
}
