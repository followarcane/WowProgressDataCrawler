package followarcane.wowdatacrawler.api.v1.responses;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WarcraftLogsDataResponse {
    private String zoneName;
    private String metric;
    private String difficulty;
    private Double bestPerformanceAverage;
    /** WCL difficulty ids with parses (Mythic=5, Heroic=4, Normal=3), highest first when present. */
    private List<Integer> availableDifficulties;
}
