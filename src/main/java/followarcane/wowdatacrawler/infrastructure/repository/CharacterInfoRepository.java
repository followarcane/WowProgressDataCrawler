package followarcane.wowdatacrawler.infrastructure.repository;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CharacterInfoRepository extends JpaRepository<CharacterInfo, Long> {
    CharacterInfo findByName(String charName);

    List<CharacterInfo> findByLfgActiveTrue();

    @Query("SELECT c FROM character_info c WHERE LOWER(c.region) = LOWER(:region) AND LOWER(c.name) = LOWER(:name)")
    List<CharacterInfo> findByRegionAndNameIgnoreCase(
            @Param("region") String region,
            @Param("name") String name);
}
