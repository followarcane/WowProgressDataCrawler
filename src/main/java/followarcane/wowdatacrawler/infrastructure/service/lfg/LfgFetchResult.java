package followarcane.wowdatacrawler.infrastructure.service.lfg;

import followarcane.wowdatacrawler.domain.model.CharacterInfo;
import followarcane.wowdatacrawler.domain.model.LfgSource;
import lombok.Getter;

import java.util.Collections;
import java.util.List;

@Getter
public final class LfgFetchResult {

    private final LfgSource source;
    private final boolean success;
    private final List<CharacterInfo> characters;
    private final String errorMessage;

    private LfgFetchResult(LfgSource source, boolean success, List<CharacterInfo> characters, String errorMessage) {
        this.source = source;
        this.success = success;
        this.characters = characters == null ? List.of() : List.copyOf(characters);
        this.errorMessage = errorMessage;
    }

    public static LfgFetchResult ok(LfgSource source, List<CharacterInfo> characters) {
        return new LfgFetchResult(source, true, characters, null);
    }

    public static LfgFetchResult fail(LfgSource source, String errorMessage) {
        return new LfgFetchResult(source, false, Collections.emptyList(), errorMessage);
    }

    public static LfgFetchResult disabled(LfgSource source) {
        return new LfgFetchResult(source, false, Collections.emptyList(), "disabled");
    }
}
