package followarcane.wowdatacrawler.api.v1.responses;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One raid-availability window in the player's own timezone ({@code scheduleTimezone}).
 * Minutes are past local midnight; null when the player gave a day without hours.
 */
@Data
@Builder
@NoArgsConstructor // required: Jackson reads the stored schedule_days JSON into this type
@AllArgsConstructor
public class RaidScheduleDayResponse {
    /** 0 = Sunday … 6 = Saturday. */
    private Integer dayOfWeek;
    private Integer startMinutes;
    private Integer endMinutes;
    private Boolean optional;
}
