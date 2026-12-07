package com.processpuzzle.starter.adapter.inbound;

import com.processpuzzle.starter.model.CatalogStarter;
import com.processpuzzle.starter.model.CatalogStarterVersion;
import com.processpuzzle.starter.model.DefinitionKind;
import com.processpuzzle.starter.model.DraftImportItem;
import com.processpuzzle.starter.model.DraftImportPending;
import com.processpuzzle.starter.model.DraftImportProblem;
import com.processpuzzle.starter.model.ImportError;
import com.processpuzzle.starter.model.ImportReportItem;
import com.processpuzzle.starter.model.ImportSummary;
import com.processpuzzle.starter.model.InstalledStarter;
import com.processpuzzle.starter.registry.StarterCatalog;
import com.processpuzzle.starter.usecase.DraftImportReport;
import com.processpuzzle.starter.usecase.ImportReport;
import com.processpuzzle.starter.usecase.ListInstalledStarters;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/** Maps the use cases' results onto base-starter-api.yaml's models. */
@Component
public class StarterMapper {

    public com.processpuzzle.starter.model.ImportReport toModel(ImportReport report) {
        com.processpuzzle.starter.model.ImportReport model = new com.processpuzzle.starter.model.ImportReport()
                .dryRun(report.dryRun())
                .status(switch (report.status()) {
                    case APPLIED -> com.processpuzzle.starter.model.ImportReport.StatusEnum.APPLIED;
                    case WOULD_APPLY -> com.processpuzzle.starter.model.ImportReport.StatusEnum.WOULD_APPLY;
                    case REJECTED -> com.processpuzzle.starter.model.ImportReport.StatusEnum.REJECTED;
                })
                .starterId(report.starterId())
                .version(report.version())
                .summary(new ImportSummary()
                        .created((int) report.created())
                        .updated((int) report.updated())
                        .deleted((int) report.deleted()));
        report.items().forEach(item -> model.addItemsItem(new ImportReportItem()
                .kind(DefinitionKind.fromValue(item.kind()))
                .key(item.key())
                .action(switch (item.action()) {
                    case CREATE -> ImportReportItem.ActionEnum.CREATE;
                    case UPDATE -> ImportReportItem.ActionEnum.UPDATE;
                    case DELETE -> ImportReportItem.ActionEnum.DELETE;
                    case KEEP -> ImportReportItem.ActionEnum.KEEP;
                })));
        report.errors().forEach(error -> model.addErrorsItem(new ImportError().file(error.file()).message(error.message())));
        report.warnings().forEach(model::addWarningsItem);
        report.exportDifferences().forEach(difference -> model.addExportDifferencesItem(new ImportError().file(difference.file()).message(difference.message())));
        return model;
    }

    public com.processpuzzle.starter.model.DraftImportReport toModel(DraftImportReport report) {
        com.processpuzzle.starter.model.DraftImportReport model = new com.processpuzzle.starter.model.DraftImportReport()
                .dryRun(report.dryRun())
                .status(switch (report.status()) {
                    case APPLIED -> com.processpuzzle.starter.model.DraftImportReport.StatusEnum.APPLIED;
                    case WOULD_APPLY -> com.processpuzzle.starter.model.DraftImportReport.StatusEnum.WOULD_APPLY;
                    case REJECTED -> com.processpuzzle.starter.model.DraftImportReport.StatusEnum.REJECTED;
                })
                .scope(report.scope())
                .migrationSteps(report.migrationSteps());
        report.items().forEach(item -> model.addItemsItem(new DraftImportItem()
                .kind(item.kind())
                .key(item.key())
                .note(item.note())
                .action(switch (item.action()) {
                    case ADD -> DraftImportItem.ActionEnum.ADD;
                    case REPLACE -> DraftImportItem.ActionEnum.REPLACE;
                    case UNCHANGED -> DraftImportItem.ActionEnum.UNCHANGED;
                    case REMOVE -> DraftImportItem.ActionEnum.REMOVE;
                    case KEEP_IN_USE -> DraftImportItem.ActionEnum.KEEP_IN_USE;
                })));
        report.pendingDrafts().forEach(pending -> model.addPendingDraftsItem(new DraftImportPending()
                .kind(pending.kind())
                .key(pending.key())
                .change(DraftImportPending.ChangeEnum.fromValue(pending.change().toLowerCase(java.util.Locale.ROOT)))));
        report.releaseProblems().forEach(problem -> model.addReleaseProblemsItem(new DraftImportProblem()
                .severity(DraftImportProblem.SeverityEnum.fromValue(problem.severity().toLowerCase(java.util.Locale.ROOT)))
                .kind(problem.kind())
                .key(problem.key())
                .subject(problem.subject())
                .message(problem.message())));
        report.errors().forEach(error -> model.addErrorsItem(new ImportError().file(error.file()).message(error.message())));
        report.warnings().forEach(model::addWarningsItem);
        return model;
    }

    public InstalledStarter toModel(ListInstalledStarters.View view) {
        return new InstalledStarter()
                .starterId(view.starterId())
                .version(view.version())
                .installedAt(view.installedAt().atOffset(ZoneOffset.UTC))
                .installedBy(view.installedBy())
                .customizedDefinitions(view.customizedDefinitions())
                .offeredVersion(view.offeredVersion())
                .upgradeAvailable(view.upgradeAvailable())
                .domainStarter(view.domainStarter());
    }

    public com.processpuzzle.starter.model.ExportReport toModel(com.processpuzzle.starter.usecase.ExportReport report) {
        com.processpuzzle.starter.model.ExportReport model = new com.processpuzzle.starter.model.ExportReport()
                .scope(report.scope())
                .id(report.id())
                .version(report.version())
                .carried(report.carried())
                .warnings(report.warnings());
        report.files().forEach(file -> model.addFilesItem(
                new com.processpuzzle.starter.model.ExportFile().path(file.path()).kind(file.kind())));
        report.notReleased().forEach(left -> model.addNotReleasedItem(
                new com.processpuzzle.starter.model.ExportLeftOut().kind(DefinitionKind.fromValue(left.kind())).key(left.key())));
        return model;
    }

    public com.processpuzzle.starter.model.UpgradeReport toModel(com.processpuzzle.starter.usecase.UpgradeReport report) {
        com.processpuzzle.starter.model.UpgradeReport model = new com.processpuzzle.starter.model.UpgradeReport()
                .dryRun(report.dryRun())
                .status(switch (report.status()) {
                    case APPLIED -> com.processpuzzle.starter.model.UpgradeReport.StatusEnum.APPLIED;
                    case WOULD_APPLY -> com.processpuzzle.starter.model.UpgradeReport.StatusEnum.WOULD_APPLY;
                    case REJECTED -> com.processpuzzle.starter.model.UpgradeReport.StatusEnum.REJECTED;
                })
                .starterId(report.starterId())
                .fromVersion(report.fromVersion())
                .toVersion(report.toVersion())
                .skippedKinds(report.skippedKinds())
                .warnings(report.warnings());
        report.items().forEach(item -> model.addItemsItem(new com.processpuzzle.starter.model.UpgradeReportItem()
                .kind(DefinitionKind.fromValue(item.kind()))
                .key(item.key())
                .action(com.processpuzzle.starter.model.UpgradeReportItem.ActionEnum.fromValue(
                        item.action().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-')))
                .note(item.note())));
        report.migrationSteps().forEach(step -> model.addMigrationStepsItem(new com.processpuzzle.starter.model.UpgradeMigrationStep()
                .kind(step.kind()).key(step.key()).operation(step.operation()).subject(step.subject())));
        report.errors().forEach(error -> model.addErrorsItem(new ImportError().file(error.file()).message(error.message())));
        return model;
    }

    public CatalogStarter toModel(StarterCatalog.Starter starter) {
        CatalogStarter model = new CatalogStarter()
                .id(starter.id())
                .name(starter.name() == null ? starter.id() : starter.name())
                .description(starter.description())
                .author(starter.author())
                .license(starter.license())
                .category(starter.category())
                .tags(starter.tags());
        starter.versions().forEach(version -> model.addVersionsItem(new CatalogStarterVersion()
                .version(version.version())
                .publishedAt(publishedAt(version.publishedAt()))
                .status(StarterCatalog.Version.DEPRECATED.equals(version.effectiveStatus())
                        ? CatalogStarterVersion.StatusEnum.DEPRECATED
                        : CatalogStarterVersion.StatusEnum.PUBLISHED)));
        return model;
    }

    /** CI writes an instant; a bare date, as early hand-written catalogs have, reads as its UTC midnight. */
    static OffsetDateTime publishedAt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value).atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException notAnInstant) {
            try {
                return LocalDate.parse(value).atStartOfDay().atOffset(ZoneOffset.UTC);
            } catch (DateTimeParseException notADate) {
                return null;
            }
        }
    }
}
