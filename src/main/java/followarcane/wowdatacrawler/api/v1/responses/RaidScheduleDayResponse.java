package followarcane.wowdatacrawler.api.v1.responses;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RaidScheduleDayResponse {
    /** 0 = Sunday … 6 = Saturday (Raider.IO convention). */
    private Integer dayOfWeek;
    private Integer startMinutes;
    private Integer endMinutes;
    private Boolean optional;
}
