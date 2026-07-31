package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class LfgMergeService {

    /**
     * Merge WP + RIO lists by region+realm+name. WP wins as primary source when both present.
     */
    public List<CharacterInfo> merge(List<CharacterInfo> wowProgress, List<CharacterInfo> raiderIo) {
        Map<String, CharacterInfo> byKey = new LinkedHashMap<>();

        for (CharacterInfo wp : wowProgress) {
            byKey.put(LfgSourceSupport.dedupeKey(wp), copyShallow(wp));
        }

        for (CharacterInfo rio : raiderIo) {
            String key = LfgSourceSupport.dedupeKey(rio);
            CharacterInfo existing = byKey.get(key);
            if (existing == null) {
                byKey.put(key, copyShallow(rio));
            } else {
                LfgSourceSupport.mergeSourceOnto(existing, rio);
            }
        }

        return new ArrayList<>(byKey.values());
    }

    /**
     * Keep DB rows for a failed source so one outage does not wipe the other.
     */
    public List<CharacterInfo> fallbackFromExisting(List<CharacterInfo> existing, LfgSource source) {
        List<CharacterInfo> out = new ArrayList<>();
        for (CharacterInfo c : existing) {
            if (LfgSourceSupport.hasSource(c, source)) {
                CharacterInfo copy = copyShallow(c);
                // Re-tag as only this source for re-merge (other source comes from fresh fetch)
                LfgSourceSupport.applySources(copy, source);
                out.add(copy);
            }
        }
        return out;
    }

    private static CharacterInfo copyShallow(CharacterInfo c) {
        return CharacterInfo.builder()
                .name(c.getName())
                .guild(c.getGuild())
                .region(c.getRegion())
                .realm(c.getRealm())
                .ranking(c.getRanking())
                .itemLevel(c.getItemLevel())
                .commentary(c.getCommentary())
                .languages(c.getLanguages())
                .source(c.getSource())
                .sources(c.getSources())
                .lfgOpenedAt(c.getLfgOpenedAt())
                .scheduleTimezone(c.getScheduleTimezone())
                .scheduleType(c.getScheduleType())
                .scheduleDays(c.getScheduleDays())
                .commitmentDaysMin(c.getCommitmentDaysMin())
                .commitmentDaysMax(c.getCommitmentDaysMax())
                .commitmentHoursMin(c.getCommitmentHoursMin())
                .commitmentHoursMax(c.getCommitmentHoursMax())
                .isRussian(c.isRussian())
                .build();
    }
}
