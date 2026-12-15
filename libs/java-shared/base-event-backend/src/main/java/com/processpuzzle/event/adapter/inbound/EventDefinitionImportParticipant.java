package com.processpuzzle.event.adapter.inbound;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionYaml;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.event.domain.EventDefinition;
import com.processpuzzle.event.domain.EventDefinitionRepository;
import com.processpuzzle.event.usecase.DeleteEventDefinition;
import com.processpuzzle.event.usecase.ImportEventDefinitions;
import com.processpuzzle.event.usecase.ImportOutcome;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Component;

/**
 * Imports a Business Starter's event files, in the {@code event-definitions:} YAML format, as drafts through
 * {@link ImportEventDefinitions}. Released by {@link EventDefinitionReleaseParticipant} like any other draft.
 *
 * <p>Events are not exported, but they are upgraded definition by definition, so a common that gained events after
 * its first rollout receives them with its next version.
 */
@Component
public class EventDefinitionImportParticipant implements DefinitionImportParticipant {

    private final ImportEventDefinitions importDefinitions;
    private static final String LIST = "event-definitions";
    private static final String KEY = "id";

    private final EventDefinitionRepository repository;
    private final DeleteEventDefinition deleteDefinition;

    public EventDefinitionImportParticipant(ImportEventDefinitions importDefinitions, EventDefinitionRepository repository,
                                            DeleteEventDefinition deleteDefinition) {
        this.importDefinitions = importDefinitions;
        this.repository = repository;
        this.deleteDefinition = deleteDefinition;
    }

    @Override
    public boolean supportsUpgrade() {
        return true;
    }

    @Override
    public Set<String> keysIn(String fileName, byte[] yaml) {
        return DefinitionYaml.keys(yaml, LIST, KEY);
    }

    @Override
    public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        return keysIn(fileName, yaml).stream().noneMatch(keys::contains)
                ? new ParticipantResult(List.of(), List.of())
                : apply(orgKey, fileName, DefinitionYaml.only(yaml, LIST, KEY, keys));
    }

    @Override
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, id -> deleteDefinition.delete(orgKey, id));
    }

    @Override
    public String kind() {
        return DefinitionKinds.EVENT;
    }

    @Override
    public int order() {
        return DefinitionKinds.EVENT_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        Set<String> existing;
        ImportOutcome outcome;
        try {
            existing = draftIds(orgKey);
            outcome = importDefinitions.execute(orgKey, new ByteArrayInputStream(yaml));
        } catch (IOException | RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": " + e.getMessage()));
        }
        if (!outcome.errors().isEmpty()) {
            return ParticipantResult.rejected(outcome.errors().stream().map(error -> fileName + ": " + error).toList());
        }
        List<ImportedItem> items = outcome.written().stream()
                .map(id -> new ImportedItem(id, existing.contains(id) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE))
                .toList();
        return new ParticipantResult(items, List.of());
    }

    @Override
    public List<String> removeAll(String orgKey) {
        List<String> ids = List.copyOf(draftIds(orgKey));
        repository.deleteByOrgKeyAndChannel(orgKey, Channel.DRAFT);
        return ids;
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        for (EventDefinition event : repository.findByOrgKeyAndChannelOrderByIdAsc(orgKey, Channel.DRAFT)) {
            if (keys.contains(event.getId())) {
                fingerprints.put(event.getId(), EventDefinitionReleaseParticipant.fingerprint(event));
            }
        }
        return fingerprints;
    }

    private Set<String> draftIds(String orgKey) {
        Set<String> ids = new TreeSet<>();
        repository.findByOrgKeyAndChannelOrderByIdAsc(orgKey, Channel.DRAFT).forEach(event -> ids.add(event.getId()));
        return ids;
    }
}
