package followarcane.wowdatacrawler.infrastructure.service;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgSourceSupport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CrawlHealthFormatTest {

    @Test
    void formatIncludesSourceBreakdown() {
        CharacterInfo wp = CharacterInfo.builder().name("A").region("EU").realm("X").build();
        LfgSourceSupport.applySources(wp, LfgSource.WOWPROGRESS);
        CharacterInfo rio = CharacterInfo.builder().name("B").region("EU").realm("Y").build();
        LfgSourceSupport.applySources(rio, LfgSource.RAIDERIO);
        CharacterInfo both = CharacterInfo.builder().name("C").region("EU").realm("Z").build();
        LfgSourceSupport.applySources(both, LfgSource.WOWPROGRESS, LfgSource.RAIDERIO);

        String body = WowDataCrawlerService.formatCrawlHealth(List.of(wp, rio, both), 2, 2, true, true);
        assertTrue(body.contains("Total **3**"));
        assertTrue(body.contains("WoWProgress fetch: **2**"));
        assertTrue(body.contains("Raider.IO fetch: **2**"));
        assertTrue(body.contains("**1** / **1** / **1**"));
    }
}
