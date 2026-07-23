package followarcane.wowdatacrawler.infrastructure.service.lfg;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LfgLanguageMapperTest {

    @Test
    void mapsIsoCodesToFeLabels() {
        assertEquals("English, Czech", LfgLanguageMapper.toDisplayCsv(List.of("en", "cs", "")));
        assertEquals("English", LfgLanguageMapper.toDisplayLabel("en"));
        assertEquals("English, Serbian", LfgLanguageMapper.toDisplayCsv(List.of("en", "sh", "sr")));
        assertNull(LfgLanguageMapper.toDisplayCsv(List.of()));
        assertNull(LfgLanguageMapper.toDisplayLabel("xx"));
    }
}
