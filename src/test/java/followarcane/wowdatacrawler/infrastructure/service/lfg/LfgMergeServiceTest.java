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
    }

    @Test
    void urlBuildersProduceExpectedPaths() {
        assertEquals(
                "https://www.wowprogress.com/character/eu/Tarren-Mill/Camsu",
                LfgSourceSupport.wowProgressUrl("EU", "Tarren Mill", "Camsu"));
        assertEquals(
                "https://raider.io/characters/eu/tarren-mill/Camsu",
                LfgSourceSupport.raiderIoUrl("EU", "Tarren Mill", "Camsu"));
    }
}
