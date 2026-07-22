package followarcane.wowdatacrawler.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import javax.persistence.*;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Builder
@Data
@Entity(name = "character_info")
@ToString(exclude = {"raiderIOData", "raidProgressions", "warcraftLogsData", "bossRanks"})
public class CharacterInfo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    private String name;
    private String guild;
    private String region;
    private String realm;
    private String ranking;
    @Column(length = 2000)
    private String commentary;
    private String languages;

    /** LFG list origin — WOWPROGRESS today; RAIDERIO when Faz E lands. */
    @Column(length = 32)
    private String source;

    @JsonIgnore
    private boolean isRussian = false;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "raider_io_data_id", referencedColumnName = "id")
    private RaiderIOData raiderIOData;

    @OneToMany(mappedBy = "characterInfo", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    private List<RaidProgression> raidProgressions;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "warcraft_logs_data_id", referencedColumnName = "id")
    private WarcraftLogsData warcraftLogsData;

    @OneToMany(mappedBy = "characterInfo", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    private List<BossRank> bossRanks;
}
