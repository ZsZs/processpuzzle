package com.processpuzzle.rule.adapter.inbound;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.core.definition.CanonicalJson;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionYaml;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlDocument;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlEntry;
import com.processpuzzle.rule.usecase.DeleteRule;
import com.processpuzzle.rule.usecase.ExportRules;
import com.processpuzzle.rule.usecase.ImportOutcome;
import com.processpuzzle.rule.usecase.ImportRules;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Imports a Business Starter's rule files, in the {@code sample-rules/} YAML format, through
 * {@link ImportRules}. The key is the rule id.
 *
 * <p>{@code ImportRules} reports totals only, so which rules already existed is read beforehand from
 * {@link ExportRules} — the same export that answers {@link #fingerprints}.
 */
@Component
public class RuleImportParticipant implements DefinitionImportParticipant {

    private final ImportRules importRules;
    private final ExportRules exportRules;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private final DeleteRule deleteRule;

    public RuleImportParticipant(ImportRules importRules, ExportRules exportRules, DeleteRule deleteRule) {
        this.importRules = importRules;
        this.exportRules = exportRules;
        this.deleteRule = deleteRule;
    }

    private static final String LIST = "rules";
    private static final String KEY = "id";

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

    /** The designer's delete, which refuses a rule another rule still extends. */
    @Override
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, id -> deleteRule.execute(orgKey, id));
    }

    @Override
    public String kind() {
        return DefinitionKinds.RULE;
    }

    @Override
    public int order() {
        return DefinitionKinds.RULE_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        List<RuleYamlEntry> entries;
        try {
            entries = entries(yaml);
        } catch (IOException e) {
            return ParticipantResult.rejected(List.of(fileName + ": not a readable rule file: " + e.getMessage()));
        }
        Set<String> existing;
        ImportOutcome outcome;
        try {
            existing = currentRules(orgKey).keySet();
            outcome = importRules.execute(orgKey, new ByteArrayInputStream(yaml));
        } catch (IOException | RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": " + e.getMessage()));
        }
        if (!outcome.errors().isEmpty()) {
            return ParticipantResult.rejected(outcome.errors().stream().map(error -> fileName + ": " + error).toList());
        }

        List<ImportedItem> items = entries.stream()
                .map(RuleYamlEntry::id)
                .filter(Objects::nonNull)
                .distinct()
                .map(id -> new ImportedItem(id, existing.contains(id) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE))
                .toList();
        return new ParticipantResult(items, List.of());
    }

    @Override
    public List<String> removeAll(String orgKey) {
        return importRules.removeAll(orgKey);
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        currentRules(orgKey).forEach((id, entry) -> {
            if (keys.contains(id)) {
                fingerprints.put(id, CanonicalJson.of(entry, Set.of()));
            }
        });
        return fingerprints;
    }

    @Override
    public boolean supportsExport() {
        return true;
    }

    /** Every rule id the organization holds, in either revision, so a never-released rule is named too. */
    @Override
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            exportRules.entries(orgKey, channel).forEach(entry -> keys.add(entry.id()));
        }
        return keys;
    }

    /**
     * One file per released rule, {@code rules/<id>.yaml}. A rule that extends another comes after it: a bundle applies
     * its files in order and the import checks an {@code extends} against the rules that exist by then.
     */
    @Override
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, RuleYamlEntry> released = new LinkedHashMap<>();
        exportRules.entries(orgKey, channel).forEach(entry -> released.put(entry.id(), entry));

        List<ExportedFile> files = new ArrayList<>();
        Set<String> written = new LinkedHashSet<>();
        keys.stream().sorted().forEach(id -> writeWithParents(id, keys, released, written, files));
        Set<String> notReleased = new LinkedHashSet<>(keys);
        notReleased.removeAll(released.keySet());
        return new ExportResult(files, notReleased);
    }

    /** Writes a rule after the rules it extends, as far as those are exported as well. */
    private static void writeWithParents(String id, Set<String> keys, Map<String, RuleYamlEntry> released,
                                         Set<String> written, List<ExportedFile> files) {
        RuleYamlEntry entry = released.get(id);
        if (entry == null || !written.add(id)) {
            return;
        }
        if (entry.extendsRuleId() != null && keys.contains(entry.extendsRuleId())) {
            writeWithParents(entry.extendsRuleId(), keys, released, written, files);
        }
        byte[] yaml = CanonicalYaml.of(new RuleYamlDocument(List.of(entry)), Set.of());
        files.add(new ExportedFile("rules/" + ExportedFile.fileName(id) + ".yaml", yaml));
    }

    private Map<String, RuleYamlEntry> currentRules(String orgKey) {
        try {
            Map<String, RuleYamlEntry> byId = new LinkedHashMap<>();
            entries(exportRules.execute(orgKey, null)).forEach(entry -> byId.put(entry.id(), entry));
            return byId;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read the rules of '" + orgKey + "'", e);
        }
    }

    private List<RuleYamlEntry> entries(byte[] yaml) throws IOException {
        RuleYamlDocument document = yamlMapper.readValue(yaml, RuleYamlDocument.class);
        return document == null || document.rules() == null ? List.of() : document.rules();
    }
}
