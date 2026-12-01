package com.processpuzzle.calculation.adapter.inbound;

import com.processpuzzle.calculation.domain.CalculationDefinition;
import com.processpuzzle.calculation.domain.definition.CalculationParser;
import com.processpuzzle.calculation.usecase.DeleteCalculationDefinition;
import com.processpuzzle.calculation.usecase.FindCalculationDefinition;
import com.processpuzzle.calculation.usecase.ImportCalculationDefinitions;
import com.processpuzzle.calculation.usecase.ImportOutcome;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionImportParticipant;
import com.processpuzzle.core.definition.DefinitionRemoval;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.ExportResult;
import com.processpuzzle.core.definition.ExportedFile;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Imports a Business Starter's calculation files — the seed format, one calculation per YAML document — through
 * {@link ImportCalculationDefinitions}. The key is the calculation id; the fingerprint its source.
 */
@Component
public class CalculationImportParticipant implements DefinitionImportParticipant {

    private static final String CRLF = new String(new char[] {13, 10});
    private static final String LF = String.valueOf((char) 10);

    private final ImportCalculationDefinitions importer;
    private final FindCalculationDefinition find;
    private final DeleteCalculationDefinition deleteDefinition;

    public CalculationImportParticipant(ImportCalculationDefinitions importer, FindCalculationDefinition find,
                                        DeleteCalculationDefinition deleteDefinition) {
        this.importer = importer;
        this.find = find;
        this.deleteDefinition = deleteDefinition;
    }

    @Override
    public boolean supportsUpgrade() {
        return true;
    }

    /** The ids of the file's documents; a document that cannot be read has none, and is reported when the file is applied. */
    @Override
    public Set<String> keysIn(String fileName, byte[] yaml) {
        Set<String> ids = new LinkedHashSet<>();
        for (String document : CalculationParser.documents(new String(yaml, StandardCharsets.UTF_8))) {
            CalculationParser.Parsed parsed = CalculationParser.parse(document);
            if (parsed.isParsed() && parsed.model().id() != null) {
                ids.add(parsed.model().id());
            }
        }
        return ids;
    }

    /** The file with only the documents of these ids, still one calculation per document. */
    @Override
    public ParticipantResult applyOnly(String orgKey, String fileName, byte[] yaml, Set<String> keys) {
        List<String> kept = new ArrayList<>();
        for (String document : CalculationParser.documents(new String(yaml, StandardCharsets.UTF_8))) {
            CalculationParser.Parsed parsed = CalculationParser.parse(document);
            if (!parsed.isParsed() || keys.contains(parsed.model().id())) {
                kept.add(document);
            }
        }
        return kept.isEmpty() ? new ParticipantResult(List.of(), List.of())
                : apply(orgKey, fileName, String.join("---\n", kept).getBytes(StandardCharsets.UTF_8));
    }

    /** The designer's delete of a calculation's draft. */
    @Override
    public DefinitionRemoval removeDrafts(String orgKey, Set<String> keys) {
        return DefinitionRemoval.removing(keys, id -> deleteDefinition.delete(orgKey, id));
    }

    @Override
    public String kind() {
        return DefinitionKinds.CALCULATION;
    }

    @Override
    public int order() {
        return DefinitionKinds.CALCULATION_ORDER;
    }

    @Override
    public ParticipantResult apply(String orgKey, String fileName, byte[] yaml) {
        Set<String> existing = drafts(orgKey).keySet();
        ImportOutcome outcome;
        try {
            outcome = importer.execute(orgKey, new String(yaml, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return ParticipantResult.rejected(List.of(fileName + ": " + e.getMessage()));
        }
        if (!outcome.errors().isEmpty()) {
            return ParticipantResult.rejected(outcome.errors().stream().map(error -> fileName + ": " + error).toList());
        }
        return new ParticipantResult(outcome.written().stream()
                .map(id -> new ImportedItem(id, existing.contains(id) ? ImportedItem.Action.UPDATE : ImportedItem.Action.CREATE))
                .toList(), List.of());
    }

    @Override
    public List<String> removeAll(String orgKey) {
        return importer.removeAll(orgKey);
    }

    @Override
    public Map<String, String> fingerprints(String orgKey, Set<String> keys) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        drafts(orgKey).forEach((id, definition) -> {
            if (keys.contains(id)) {
                fingerprints.put(id, CalculationReleaseParticipant.fingerprint(definition));
            }
        });
        return fingerprints;
    }

    @Override
    public boolean supportsExport() {
        return true;
    }

    /** Every calculation id the organization holds, in either revision, so a never-released one is named too. */
    @Override
    public Set<String> allKeys(String orgKey) {
        Set<String> keys = new java.util.TreeSet<>();
        for (Channel channel : Channel.values()) {
            find.findAll(orgKey, channel).forEach(definition -> keys.add(definition.getId()));
        }
        return keys;
    }

    /**
     * One file per released calculation, {@code calculations/<id>.yaml}, holding its source text. The source is what the
     * author wrote, comments and layout included, and the fingerprint is that text, so it is written as it is rather
     * than re-serialized, which would drop the comments and change the fingerprint. Only what an import normalizes anyway
     * is normalized: LF line endings, no blank lines around it, one trailing newline.
     */
    @Override
    public ExportResult export(String orgKey, Set<String> keys) {
        return export(orgKey, keys, Channel.RELEASED);
    }

    public ExportResult export(String orgKey, Set<String> keys, Channel channel) {
        Map<String, CalculationDefinition> released = find.findAll(orgKey, channel).stream()
                .collect(Collectors.toMap(CalculationDefinition::getId, definition -> definition, (a, b) -> a, LinkedHashMap::new));

        List<ExportedFile> files = keys.stream().sorted().filter(released::containsKey)
                .map(id -> new ExportedFile("calculations/" + ExportedFile.fileName(id) + ".yaml",
                        normalized(released.get(id).getSource()).getBytes(StandardCharsets.UTF_8)))
                .toList();
        Set<String> notReleased = new LinkedHashSet<>(keys);
        notReleased.removeAll(released.keySet());
        return new ExportResult(files, notReleased);
    }

    private static String normalized(String source) {
        return source.replace(CRLF, LF).strip() + LF;
    }

    private Map<String, CalculationDefinition> drafts(String orgKey) {
        return find.findAll(orgKey, Channel.DRAFT).stream()
                .collect(Collectors.toMap(CalculationDefinition::getId, definition -> definition, (a, b) -> a, LinkedHashMap::new));
    }
}
