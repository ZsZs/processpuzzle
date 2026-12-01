package com.processpuzzle.state.adapter.inbound;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.core.definition.CanonicalJson;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionYaml;
import com.processpuzzle.state.adapter.inbound.dto.StateMachineYamlDocument;
import com.processpuzzle.state.adapter.inbound.dto.StateMachineYamlEntry;
import com.processpuzzle.state.usecase.DeleteStateMachineDefinition;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.state.usecase.ExportStateMachineDefinitions;
import com.processpuzzle.state.usecase.ImportOutcome;
import com.processpuzzle.state.usecase.ImportStateMachineDefinitions;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Imports a Business Starter's state machine files, in the {@code default-state-machines/} YAML
 * format, through {@link ImportStateMachineDefinitions}. The key is the governed entity's name.
 *
 * <p>Runs after the entity participant: every machine's {@code stateAttributeKey} is validated
 * against the entity definition it names, which may have arrived in the same bundle.
 */
@Component
public class StateMachineImportParticipant implements DefinitionImportParticipant {

    private final ImportStateMachineDefinitions importDefinitions;
    private final ExportStateMachineDefinitions exportDefinitions;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());

    private final DeleteStateMachineDefinition deleteDefinition;

    public StateMachineImportParticipant(ImportStateMachineDefinitions importDefinitions,
                                         ExportStateMachineDefinitions exportDefinitions,
                                         DeleteStateMachineDefinition deleteDefinition) {
        this.importDefinitions = importDefinitions;
        this.exportDefinitions = exportDefinitions;
        this.deleteDefinition = deleteDefinition;
    }

    private static final String LIST = "stateMachines";
    private static final String KEY = "entityName";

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

    /** The designer's delete, which takes the machine's diagram layout with it. */
    @Override
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, entityName -> deleteDefinition.execute(orgKey, entityName));
    }

    @Override
    public String kind() {
        return DefinitionKinds.STATE;
    }

    @Override
    public int order() {
        return DefinitionKinds.STATE_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        Set<String> entityNames;
        try {
            entityNames = entries(yaml).keySet();
        } catch (IOException e) {
            return ParticipantResult.rejected(List.of(fileName + ": not a readable state machine file: " + e.getMessage()));
        }
        Set<String> existing;
        ImportOutcome outcome;
        try {
            existing = currentMachines(orgKey).keySet();
            outcome = importDefinitions.execute(orgKey, new ByteArrayInputStream(yaml));
        } catch (IOException | RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": " + e.getMessage()));
        }
        if (!outcome.errors().isEmpty()) {
            return ParticipantResult.rejected(outcome.errors().stream().map(error -> fileName + ": " + error).toList());
        }

        List<ImportedItem> items = entityNames.stream()
                .map(name -> new ImportedItem(name, existing.contains(name) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE))
                .toList();
        return new ParticipantResult(items, List.of());
    }

    @Override
    public List<String> removeAll(String orgKey) {
        return importDefinitions.removeAll(orgKey);
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        currentMachines(orgKey).forEach((entityName, entry) -> {
            if (keys.contains(entityName)) {
                fingerprints.put(entityName, CanonicalJson.of(entry, Set.of()));
            }
        });
        return fingerprints;
    }

    @Override
    public boolean supportsExport() {
        return true;
    }

    /** Every entity name the organization holds a machine for, in either revision, so a never-released one is named too. */
    @Override
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            exportDefinitions.entries(orgKey, channel).forEach(entry -> keys.add(entry.entityName()));
        }
        return keys;
    }

    /**
     * One file per released machine, {@code states/<entity name>.yaml}. The machine's diagram layout is not part of the
     * seed format, so it stays behind.
     */
    @Override
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, StateMachineYamlEntry> released = new LinkedHashMap<>();
        exportDefinitions.entries(orgKey, channel).forEach(entry -> released.put(entry.entityName(), entry));

        List<ExportedFile> files = new ArrayList<>();
        keys.stream().sorted().filter(released::containsKey).forEach(entityName -> {
            byte[] yaml = CanonicalYaml.of(new StateMachineYamlDocument(List.of(released.get(entityName))), Set.of());
            files.add(new ExportedFile("states/" + ExportedFile.fileName(entityName) + ".yaml", yaml));
        });
        Set<String> notReleased = new LinkedHashSet<>(keys);
        notReleased.removeAll(released.keySet());
        return new ExportResult(files, notReleased);
    }

    private Map<String, JsonNode> currentMachines(String orgKey) {
        try {
            return entries(exportDefinitions.execute(orgKey, null));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read the state machines of '" + orgKey + "'", e);
        }
    }

    /** By entity name, read as a tree: only the key is needed here, the use case does the parsing proper. */
    private Map<String, JsonNode> entries(byte[] yaml) throws IOException {
        Map<String, JsonNode> byEntityName = new LinkedHashMap<>();
        JsonNode root = yamlMapper.readTree(yaml);
        JsonNode machines = root == null ? null : root.get("stateMachines");
        if (machines != null) {
            for (JsonNode machine : machines) {
                JsonNode entityName = machine.get("entityName");
                if (entityName != null && entityName.isTextual()) {
                    byEntityName.putIfAbsent(entityName.asText(), machine);
                }
            }
        }
        return byEntityName;
    }
}
