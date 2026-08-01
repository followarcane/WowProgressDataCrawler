package followarcane.wowdatacrawler.api.v1.controller;

import followarcane.wowdatacrawler.api.v1.responses.CharacterInfoResponse;
import followarcane.wowdatacrawler.domain.converter.ResponseConverter;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.infrastructure.service.repoService.CharacterInfoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
@Slf4j
@RequestMapping("/api/v1/wdc")
public class WowDataCrawlerController {

    private final CharacterInfoService characterInfoService;
    private final ResponseConverter responseConverter;

    /** Active LFG only — browse / Discord matching. */
    @GetMapping("/latest-lfg")
    public ResponseEntity<List<CharacterInfoResponse>> getLfgs() {
        List<CharacterInfo> characterInfos = characterInfoService.getActiveCharacterInfos();
        return ResponseEntity.ok(responseConverter.convert(characterInfos));
    }

    /** Active or archived profile for SEO /player pages. */
    @GetMapping("/lfg/lookup")
    public ResponseEntity<?> lookup(
            @RequestParam String region,
            @RequestParam String realm,
            @RequestParam String name) {
        if (!StringUtils.hasText(region) || !StringUtils.hasText(realm) || !StringUtils.hasText(name)) {
            return ResponseEntity.badRequest().body(Map.of("error", "region, realm, and name are required"));
        }
        return characterInfoService.lookupByRegionRealmName(region, realm, name)
                .<ResponseEntity<?>>map(c -> ResponseEntity.ok(ResponseConverter.convert(c)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Character not found")));
    }
}
