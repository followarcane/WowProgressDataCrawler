package followarcane.wowdatacrawler.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import javax.persistence.*;
import java.time.Instant;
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
    /** Equipped item level (e.g. "720") — separate from WP score in ranking */
    @Column(name = "item_level", length = 32)
    private String itemLevel;
    @Column(length = 2000)
    private String commentary;
    private String languages;

    /** Primary LFG discovery source: WOWPROGRESS | RAIDERIO */
    @Column(length = 32)
    private String source;

    /** CSV of all discovery sources, e.g. WOWPROGRESS,RAIDERIO */
    @Column(length = 64)
    private String sources;

    /**
     * When the player opened / published Looking-for-Guild (source timestamp when known,
     * otherwise first time Azerite saw them in the LFG snapshot).
     */
    @Column(name = "lfg_opened_at")
    private Instant lfgOpenedAt;

    /**
     * True while the character appears in the current Looking-for-Guild crawl.
     * False = soft-archived profile (kept for /player pages, hidden from browse).
     */
    @Column(name = "lfg_active", nullable = false)
    @Builder.Default
    private boolean lfgActive = true;

    /** Last crawl instant when this character was present in an LFG feed. */
    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    /** When the character left LFG (active → inactive). Cleared when they return. */
    @Column(name = "lfg_closed_at")
    private Instant lfgClosedAt;

    /** IANA timezone from Raider.IO LFG profile (e.g. Europe/Istanbul). */
    @Column(name = "schedule_timezone", length = 64)
    private String scheduleTimezone;

    /** Raider.IO schedule type: any, custom, etc. */
    @Column(name = "schedule_type", length = 32)
    private String scheduleType;

    /**
     * JSON array of schedule days from Raider.IO:
     * [{dayOfWeek, startMinutes, endMinutes, optional}, ...]
     */
    @Column(name = "schedule_days", columnDefinition = "TEXT")
    private String scheduleDays;

    @Column(name = "commitment_days_min")
    private Integer commitmentDaysMin;

    @Column(name = "commitment_days_max")
    private Integer commitmentDaysMax;

    @Column(name = "commitment_hours_min")
    private Integer commitmentHoursMin;

    @Column(name = "commitment_hours_max")
    private Integer commitmentHoursMax;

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
