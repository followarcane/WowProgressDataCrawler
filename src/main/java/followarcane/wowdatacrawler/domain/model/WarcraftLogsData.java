package followarcane.wowdatacrawler.domain.model;

import lombok.Data;

import javax.persistence.*;

@Data
@Entity(name = "warcraft_logs_data")
public class WarcraftLogsData {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String zoneName;
    private String metric;
    /** Primary WCL difficulty id as string (3=Normal, 4=Heroic, 5=Mythic). */
    private String difficulty;
    private Double bestPerformanceAverage;

    /**
     * Comma-separated WCL difficulty ids that have parse data for this character
     * (e.g. {@code "5,4,3"}). Used for per-difficulty deep links.
     */
    @Column(length = 64)
    private String availableDifficulties;

//    @ManyToOne
//    @JoinColumn(name = "character_info_id", referencedColumnName = "id")
//    private CharacterInfo characterInfo;
}
