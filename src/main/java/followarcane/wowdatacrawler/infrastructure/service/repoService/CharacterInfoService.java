package followarcane.wowdatacrawler.infrastructure.service.repoService;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.infrastructure.repository.CharacterInfoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor(onConstructor = @__({@Autowired}))
public class CharacterInfoService {

    private final CharacterInfoRepository characterInfoRepository;

    @Transactional(readOnly = true)
    public List<CharacterInfo> getAllCharacterInfos() {
        List<CharacterInfo> all = characterInfoRepository.findAll();
        // Touch lazy OneToMany under @BatchSize to avoid classic N+1 (batched instead)
        for (CharacterInfo c : all) {
            if (c.getRaidProgressions() != null) {
                c.getRaidProgressions().size();
            }
            if (c.getBossRanks() != null) {
                c.getBossRanks().size();
            }
        }
        return all;
    }

    @Transactional
    public void saveAll(List<CharacterInfo> list) {
        characterInfoRepository.saveAll(list);
    }

    /**
     * Atomically replace the LFG snapshot. Only call after a successful enrich pass
     * so a failed crawl never leaves an empty DB.
     */
    @Transactional
    public void replaceAll(List<CharacterInfo> list) {
        // load+delete so CascadeType.ALL / orphanRemoval run (deleteAllInBatch skips cascades)
        characterInfoRepository.deleteAll();
        characterInfoRepository.flush();
        characterInfoRepository.saveAll(list);
    }

    @Transactional
    public void deleteAll() {
        characterInfoRepository.deleteAll();
    }
}
