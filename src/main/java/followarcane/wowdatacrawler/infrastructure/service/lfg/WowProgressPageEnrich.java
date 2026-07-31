package followarcane.wowdatacrawler.infrastructure.service.lfg;

/**
 * Fields scraped from a WoWProgress character page during LFG enrich.
 */
public record WowProgressPageEnrich(
        String commentary,
        String languages,
        Integer raidsPerWeekMin,
        Integer raidsPerWeekMax
) {
    public static WowProgressPageEnrich empty() {
        return new WowProgressPageEnrich(
                "No Commentary Available",
                "No Languages Available",
                null,
                null);
    }
}
