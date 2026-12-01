package com.processpuzzle.baseentity.instances.adapters.inbound;

import com.processpuzzle.baseentity.adapter.inbound.RecordsImporter;
import com.processpuzzle.baseentity.api.BaseEntityRecordsApi;
import com.processpuzzle.baseentity.instances.usecases.inbound.ExportRecordsUseCase;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;
import com.processpuzzle.baseentity.model.RecordsExportReport;
import com.processpuzzle.baseentity.model.RecordsImportItem;
import com.processpuzzle.baseentity.model.RecordsImportReport;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Inbound REST adapter of the records export and import of base-entity-api.yaml. Thin: the work is in the use cases. */
@RestController
public class RecordsEndpoint implements BaseEntityRecordsApi {

    private static final MediaType YAML = MediaType.parseMediaType("application/x-yaml");

    private final ExportRecordsUseCase exporter;
    private final RecordsImporter importer;

    public RecordsEndpoint(ExportRecordsUseCase exporter, RecordsImporter importer) {
        this.exporter = exporter;
        this.importer = importer;
    }

    @Override
    public ResponseEntity<RecordsExportReport> exportRecordsReport(String orgKey, String entities) {
        ExportRecordsUseCase.Exported exported = exporter.export(orgKey, codes(entities));
        return ResponseEntity.ok(toModel(exported));
    }

    @Override
    public ResponseEntity<Resource> exportRecords(String orgKey, String entities) {
        ExportRecordsUseCase.Exported exported = exporter.export(orgKey, codes(entities));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("records.yaml").build().toString())
                .contentType(YAML)
                .body(new ByteArrayResource(exported.yaml()));
    }

    @Override
    public ResponseEntity<RecordsImportReport> importRecords(String orgKey, MultipartFile file, String mode, Boolean dryRun) {
        try {
            LoadRecordsUseCase.Mode loadMode = "upsert".equals(mode) ? LoadRecordsUseCase.Mode.UPSERT : LoadRecordsUseCase.Mode.ADD;
            LoadRecordsUseCase.Report report = importer.execute(orgKey, file.getBytes(), loadMode, Boolean.TRUE.equals(dryRun));
            return ResponseEntity.ok(toModel(loadMode, report));
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to read the uploaded file", e);
        }
    }

    /** The model of a report, also what the handler of a refused import answers with. */
    public static RecordsImportReport toModel(LoadRecordsUseCase.Mode mode, LoadRecordsUseCase.Report report) {
        RecordsImportReport model = new RecordsImportReport()
                .dryRun(report.dryRun())
                .mode(RecordsImportReport.ModeEnum.fromValue(mode.name().toLowerCase(Locale.ROOT)))
                .created((int) report.count(LoadRecordsUseCase.Action.CREATED))
                .updated((int) report.count(LoadRecordsUseCase.Action.UPDATED))
                .alreadyPresent((int) report.count(LoadRecordsUseCase.Action.ALREADY_PRESENT))
                .rejected((int) report.count(LoadRecordsUseCase.Action.REJECTED));
        report.items().forEach(item -> model.addItemsItem(new RecordsImportItem()
                .index(item.index())
                .entityDefinitionCode(item.code())
                .action(switch (item.action()) {
                    case CREATED -> RecordsImportItem.ActionEnum.CREATED;
                    case UPDATED -> RecordsImportItem.ActionEnum.UPDATED;
                    case KEPT -> RecordsImportItem.ActionEnum.KEPT;
                    case ALREADY_PRESENT -> RecordsImportItem.ActionEnum.ALREADY_PRESENT;
                    case REJECTED -> RecordsImportItem.ActionEnum.REJECTED;
                })
                .id(item.id())
                .detail(item.detail())));
        return model;
    }

    private static RecordsExportReport toModel(ExportRecordsUseCase.Exported exported) {
        RecordsExportReport model = new RecordsExportReport();
        exported.counts().forEach(model::putCountsItem);
        exported.warnings().forEach(model::addWarningsItem);
        return model;
    }

    private static Set<String> codes(String entities) {
        if (entities == null || entities.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(entities.split(",")).map(String::trim).filter(code -> !code.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
