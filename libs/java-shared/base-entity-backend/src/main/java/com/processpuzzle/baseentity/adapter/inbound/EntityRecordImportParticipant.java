package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.core.definition.RecordImportParticipant;
import com.processpuzzle.core.definition.RecordLoad;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Loads a bundle's seed records, written in the {@code default-entities/} YAML format (an {@code entities} list of
 * {@code entityDefinitionCode} and {@code payload}), through {@link LoadRecordsUseCase}. Runs inside the importer's
 * transaction: a refused record refuses the file, and the importer rolls the bundle back.
 */
@Component
public class EntityRecordImportParticipant implements RecordImportParticipant {

    private final LoadRecordsUseCase loader;

    public EntityRecordImportParticipant(LoadRecordsUseCase loader) {
        this.loader = loader;
    }

    @Override
    public ParticipantResult load(String orgKey, String fileName, byte[] yaml) {
        return loadFor(orgKey, fileName, yaml, Map.of()).result();
    }

    @Override
    public RecordLoad loadFor(String orgKey, String fileName, byte[] yaml, Map<String, String> baseline) {
        List<RecordInput> records;
        try {
            records = RecordsFile.parse(yaml);
        } catch (IllegalArgumentException e) {
            return new RecordLoad(ParticipantResult.rejected(List.of(e.getMessage())), List.of());
        }

        LoadRecordsUseCase.StarterOutcome outcome = loader.loadFor(orgKey, records, baseline, false);
        LoadRecordsUseCase.Report report = outcome.report();
        if (report.hasRejected()) {
            return new RecordLoad(ParticipantResult.rejected(report.items().stream()
                    .filter(item -> item.action() == LoadRecordsUseCase.Action.REJECTED)
                    .map(item -> "Record " + (item.index() + 1) + " ('" + item.code() + "') is refused: " + item.detail() + ".")
                    .toList()), List.of());
        }
        List<ImportedItem> items = report.items().stream()
                .filter(item -> item.action() == LoadRecordsUseCase.Action.CREATED || item.action() == LoadRecordsUseCase.Action.UPDATED)
                .map(item -> new ImportedItem(item.code() + " " + item.id(), item.action() == LoadRecordsUseCase.Action.CREATED
                        ? ImportedItem.Action.CREATE : ImportedItem.Action.UPDATE))
                .toList();
        return new RecordLoad(new ParticipantResult(items, List.of()), outcome.owned());
    }
}
