package followarcane.wowdatacrawler.infrastructure.service.repoService;

import followarcane.wowdatacrawler.domain.model.BossRank;
import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.RaidProgression;
import followarcane.wowdatacrawler.infrastructure.repository.CharacterInfoRepository;
import followarcane.wowdatacrawler.infrastructure.service.lfg.LfgSourceSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
public class CharacterInfoService {

    private final CharacterInfoRepository characterInfoRepository;

    @Transactional(readOnly = true)
    public List<CharacterInfo> getAllCharacterInfos() {
        return hydrate(characterInfoRepository.findAll());
    }

    @Transactional(readOnly = true)
    public List<CharacterInfo> getActiveCharacterInfos() {
        return hydrate(characterInfoRepository.findByLfgActiveTrue());
    }

    @Transactional(readOnly = true)
    public Optional<CharacterInfo> lookupByRegionRealmName(String region, String realm, String name) {
        if (region == null || realm == null || name == null) {
            return Optional.empty();
        }
        String wantRealm = LfgSourceSupport.realmSlug(realm);
        return characterInfoRepository.findByRegionAndNameIgnoreCase(region.trim(), name.trim()).stream()
                .filter(c -> LfgSourceSupport.realmSlug(c.getRealm()).equals(wantRealm))
                .findFirst()
                .map(c -> {
                    touchCollections(c);
                    return c;
                });
    }

    @Transactional
    public void saveAll(List<CharacterInfo> list) {
        characterInfoRepository.saveAll(list);
    }

    /**
     * Upsert the current LFG crawl without wiping archives.
     * Present characters become/stay active; previously-active missing ones become inactive.
     */
    @Transactional
    public void upsertActiveSnapshot(List<CharacterInfo> incoming) {
        Instant now = Instant.now();
        List<CharacterInfo> existing = getAllCharacterInfos();
        Map<String, CharacterInfo> byKey = new HashMap<>();
        for (CharacterInfo c : existing) {
            byKey.put(LfgSourceSupport.dedupeKey(c), c);
        }

        Set<String> seen = new HashSet<>();
        List<CharacterInfo> toSave = new ArrayList<>();

        for (CharacterInfo neu : incoming) {
            String key = LfgSourceSupport.dedupeKey(neu);
            seen.add(key);
            CharacterInfo cur = byKey.get(key);
            if (cur == null) {
                neu.setLfgActive(true);
                neu.setLastSeenAt(now);
                neu.setLfgClosedAt(null);
                if (neu.getLfgOpenedAt() == null) {
                    neu.setLfgOpenedAt(now);
                }
                toSave.add(neu);
            } else {
                mergeIncomingOnto(cur, neu);
                cur.setLfgActive(true);
                cur.setLastSeenAt(now);
                cur.setLfgClosedAt(null);
                toSave.add(cur);
            }
        }

        for (CharacterInfo cur : existing) {
            String key = LfgSourceSupport.dedupeKey(cur);
            if (seen.contains(key)) {
                continue;
            }
            if (cur.isLfgActive()) {
                cur.setLfgActive(false);
                cur.setLfgClosedAt(now);
                toSave.add(cur);
            }
        }

        characterInfoRepository.saveAll(toSave);
    }

    /**
     * @deprecated Prefer {@link #upsertActiveSnapshot(List)}. Kept for tests / emergency wipe.
     */
    @Deprecated
    @Transactional
    public void replaceAll(List<CharacterInfo> list) {
        characterInfoRepository.deleteAll();
        characterInfoRepository.flush();
        Instant now = Instant.now();
        for (CharacterInfo c : list) {
            c.setLfgActive(true);
            c.setLastSeenAt(now);
            c.setLfgClosedAt(null);
        }
        characterInfoRepository.saveAll(list);
    }

    @Transactional
    public void deleteAll() {
        characterInfoRepository.deleteAll();
    }

    private static void mergeIncomingOnto(CharacterInfo target, CharacterInfo incoming) {
        target.setGuild(incoming.getGuild());
        target.setRegion(incoming.getRegion());
        target.setRealm(incoming.getRealm());
        target.setName(incoming.getName());
        target.setRanking(incoming.getRanking());
        target.setItemLevel(incoming.getItemLevel());
        target.setCommentary(incoming.getCommentary());
        target.setLanguages(incoming.getLanguages());
        target.setSource(incoming.getSource());
        target.setSources(incoming.getSources());
        if (incoming.getLfgOpenedAt() != null) {
            target.setLfgOpenedAt(incoming.getLfgOpenedAt());
        }
        target.setScheduleTimezone(incoming.getScheduleTimezone());
        target.setScheduleType(incoming.getScheduleType());
        target.setScheduleDays(incoming.getScheduleDays());
        target.setCommitmentDaysMin(incoming.getCommitmentDaysMin());
        target.setCommitmentDaysMax(incoming.getCommitmentDaysMax());
        target.setCommitmentHoursMin(incoming.getCommitmentHoursMin());
        target.setCommitmentHoursMax(incoming.getCommitmentHoursMax());
        target.setRussian(incoming.isRussian());

        if (incoming.getRaiderIOData() != null) {
            target.setRaiderIOData(incoming.getRaiderIOData());
        }
        if (incoming.getWarcraftLogsData() != null) {
            target.setWarcraftLogsData(incoming.getWarcraftLogsData());
        }

        if (incoming.getRaidProgressions() != null) {
            if (target.getRaidProgressions() == null) {
                target.setRaidProgressions(new ArrayList<>());
            } else {
                target.getRaidProgressions().clear();
            }
            for (RaidProgression rp : incoming.getRaidProgressions()) {
                rp.setId(null);
                rp.setCharacterInfo(target);
                target.getRaidProgressions().add(rp);
            }
        }

        if (incoming.getBossRanks() != null) {
            if (target.getBossRanks() == null) {
                target.setBossRanks(new ArrayList<>());
            } else {
                target.getBossRanks().clear();
            }
            for (BossRank br : incoming.getBossRanks()) {
                br.setId(null);
                br.setCharacterInfo(target);
                target.getBossRanks().add(br);
            }
        }
    }

    private List<CharacterInfo> hydrate(List<CharacterInfo> all) {
        for (CharacterInfo c : all) {
            touchCollections(c);
        }
        return all;
    }

    private static void touchCollections(CharacterInfo c) {
        if (c.getRaidProgressions() != null) {
            c.getRaidProgressions().size();
        }
        if (c.getBossRanks() != null) {
            c.getBossRanks().size();
        }
    }
}
