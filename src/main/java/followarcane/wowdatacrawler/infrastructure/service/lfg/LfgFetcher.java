package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.LfgSource;

/**
 * LFG list source (WoWProgress, Raider.IO, …). Orchestrator depends on this, not concretes.
 */
public interface LfgFetcher {

    LfgSource source();

    LfgFetchResult fetch();
}
