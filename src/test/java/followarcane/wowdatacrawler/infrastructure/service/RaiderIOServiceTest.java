package followarcane.wowdatacrawler.infrastructure.service;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.RaiderIOData;
import followarcane.wowdatacrawler.infrastructure.repository.RaiderIODataRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RaiderIOServiceTest {

    @Mock
    private RaiderIODataRepository raiderIODataRepository;

    @Mock
    private RestTemplate restTemplate;

    @InjectMocks
    private RaiderIOService raiderIOService;

    @BeforeEach
    void setUp() throws Exception {
        Field raiderIOUrlField = RaiderIOService.class.getDeclaredField("raiderIOUrl");
        raiderIOUrlField.setAccessible(true);
        raiderIOUrlField.set(raiderIOService, "https://raider.io/api/v1/characters/profile");

        Field delayField = RaiderIOService.class.getDeclaredField("requestDelayMs");
        delayField.setAccessible(true);
        delayField.set(raiderIOService, 0L);
    }

    @Test
    void testFetchRaiderIOData_WithSpecialCharacters_ReturnsPartialOnHttpError() {
        when(restTemplate.getForEntity(any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.RestClientException("network"));

        CharacterInfo characterInfo = CharacterInfo.builder()
                .name("Дреннорец")
                .region("eu")
                .realm("Свежеватель Душ")
                .build();

        RaiderIOData result = raiderIOService.fetchRaiderIOData(characterInfo);

        assertNotNull(result);
        assertEquals("Дреннорец", result.getName());
    }

    @Test
    void testFetchRaiderIOData_ParsesCurrentRaidTier() {
        String body = """
                {
                  "name": "Testchar",
                  "class": "Warrior",
                  "race": "Orc",
                  "raid_progression": {
                    "the-venomous-abyss": {
                      "total_bosses": 8,
                      "mythic_bosses_killed": 0,
                      "heroic_bosses_killed": 3,
                      "normal_bosses_killed": 8
                    },
                    "tier-mn-1": {
                      "total_bosses": 9,
                      "mythic_bosses_killed": 2,
                      "heroic_bosses_killed": 9,
                      "normal_bosses_killed": 9
                    }
                  }
                }
                """;
        when(restTemplate.getForEntity(any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(body, HttpStatus.OK));

        CharacterInfo characterInfo = CharacterInfo.builder()
                .name("Testchar")
                .region("eu")
                .realm("Silvermoon")
                .build();

        RaiderIOData result = raiderIOService.fetchRaiderIOData(characterInfo);

        assertNotNull(result);
        assertNotNull(characterInfo.getRaidProgressions());
        assertEquals(2, characterInfo.getRaidProgressions().size());
        assertEquals("VS/DR/MQD", characterInfo.getRaidProgressions().get(0).getRaidName());
        assertEquals("2/9M", characterInfo.getRaidProgressions().get(0).getSummary());
        assertEquals("The Venomous Abyss", characterInfo.getRaidProgressions().get(1).getRaidName());
        assertEquals("3/8H", characterInfo.getRaidProgressions().get(1).getSummary());
    }

    @Test
    void testFetchRaiderIOData_ParsesMythicPlusScore() {
        String body = """
                {
                  "name": "Testchar",
                  "class": "Warrior",
                  "race": "Orc",
                  "mythic_plus_scores_by_season": [
                    {
                      "season": "season-tww-3",
                      "scores": { "all": 3480.5, "dps": 3400.0 }
                    }
                  ],
                  "raid_progression": {
                    "tier-mn-1": {
                      "total_bosses": 8,
                      "mythic_bosses_killed": 2,
                      "heroic_bosses_killed": 8,
                      "normal_bosses_killed": 8
                    }
                  }
                }
                """;
        when(restTemplate.getForEntity(any(), eq(String.class)))
                .thenReturn(new ResponseEntity<>(body, HttpStatus.OK));

        CharacterInfo characterInfo = CharacterInfo.builder()
                .name("Testchar")
                .region("eu")
                .realm("Silvermoon")
                .build();

        RaiderIOData result = raiderIOService.fetchRaiderIOData(characterInfo);

        assertNotNull(result);
        assertEquals(3480.5, result.getMythicPlusScore());
        assertNotNull(characterInfo.getRaidProgressions());
        assertEquals("2/8M", characterInfo.getRaidProgressions().get(0).getSummary());
    }
}
