package com.processpuzzle.starter.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.processpuzzle.starter.model.InstallStarterRequest;
import com.processpuzzle.starter.registry.StarterCatalog;
import com.processpuzzle.starter.usecase.BrowseCatalog;
import com.processpuzzle.starter.usecase.ImportBundle;
import com.processpuzzle.starter.usecase.ImportReport;
import com.processpuzzle.starter.usecase.InstallStarter;
import com.processpuzzle.starter.usecase.ListInstalledStarters;
import com.processpuzzle.starter.usecase.StarterNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

class StarterEndpointTest {

    private final BrowseCatalog catalog = mock(BrowseCatalog.class);
    private final InstallStarter installer = mock(InstallStarter.class);
    private final ImportBundle importer = mock(ImportBundle.class);
    private final ListInstalledStarters installed = mock(ListInstalledStarters.class);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final StarterMapper mapper = new StarterMapper();
    private final com.processpuzzle.starter.usecase.UpgradeStarter upgrader = mock(com.processpuzzle.starter.usecase.UpgradeStarter.class);
    private final com.processpuzzle.starter.usecase.UninstallStarter uninstaller = mock(com.processpuzzle.starter.usecase.UninstallStarter.class);
    private final com.processpuzzle.starter.usecase.ExportBundle exporter = mock(com.processpuzzle.starter.usecase.ExportBundle.class);
    private final com.processpuzzle.starter.usecase.ImportDefinitions draftImporter = mock(com.processpuzzle.starter.usecase.ImportDefinitions.class);
    private final StarterEndpoint endpoint = new StarterEndpoint(catalog, installer, importer, installed, upgrader, uninstaller, exporter, draftImporter, mapper, request);

    @Test
    void listsAndFindsCatalogStarters() {
        StarterCatalog.Starter starter = new StarterCatalog.Starter("inventory", "Inventory", null, null, null,
                null, null, null, null);
        when(catalog.list()).thenReturn(List.of(starter));
        when(catalog.get("inventory")).thenReturn(Optional.of(starter));

        var list = endpoint.listStarters();
        var detail = endpoint.getStarter("inventory");

        assertThat(list.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(list.getBody()).containsExactly(mapper.toModel(starter));
        assertThat(detail.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(detail.getBody()).isEqualTo(mapper.toModel(starter));
    }

    @Test
    void anUnknownStarterIsNotFound() {
        when(catalog.get("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> endpoint.getStarter("missing"))
                .isInstanceOf(StarterNotFoundException.class).hasMessageContaining("no starter 'missing'");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void installsTheRequestedVersionWithThePrincipalAndDryRunFlag(Boolean dryRun) {
        when(request.getUserPrincipal()).thenReturn(() -> "alice");
        boolean expectedDryRun = Boolean.TRUE.equals(dryRun);
        ImportReport report = report(expectedDryRun);
        when(installer.execute("acme", "inventory", "1.0.0", expectedDryRun, "alice")).thenReturn(report);
        InstallStarterRequest command = new InstallStarterRequest().starterId("inventory").version("1.0.0").dryRun(dryRun);

        var response = endpoint.installStarter("acme", command);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(mapper.toModel(report));
        verify(installer).execute("acme", "inventory", "1.0.0", expectedDryRun, "alice");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void importsAnUploadWithoutAPrincipalAndClosesItsStream(Boolean dryRun) throws IOException {
        MultipartFile upload = mock(MultipartFile.class);
        InputStream input = mock(InputStream.class);
        when(upload.getInputStream()).thenReturn(input);
        boolean expectedDryRun = Boolean.TRUE.equals(dryRun);
        ImportReport report = report(expectedDryRun);
        when(importer.execute("acme", input, expectedDryRun, null, null, false)).thenReturn(report);

        var response = endpoint.importBundle("acme", upload, dryRun, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(mapper.toModel(report));
        verify(importer).execute("acme", input, expectedDryRun, null, null, false);
        verify(input).close();
    }

    @Test
    void anUnreadableUploadFailsExplicitly() throws IOException {
        MultipartFile upload = mock(MultipartFile.class);
        IOException failure = new IOException("Upload unavailable");
        when(upload.getInputStream()).thenThrow(failure);

        assertThatThrownBy(() -> endpoint.importBundle("acme", upload, false, null))
                .isInstanceOf(UncheckedIOException.class).hasCause(failure)
                .hasMessageContaining("Unable to read the uploaded bundle");
        verifyNoInteractions(importer);
    }

    @Test
    void closesTheUploadWhenTheImporterRefusesIt() throws IOException {
        MultipartFile upload = mock(MultipartFile.class);
        InputStream input = mock(InputStream.class);
        when(upload.getInputStream()).thenReturn(input);
        IllegalStateException failure = new IllegalStateException("Import failed");
        when(importer.execute("acme", input, false, null, null, false)).thenThrow(failure);

        assertThatThrownBy(() -> endpoint.importBundle("acme", upload, false, null)).isSameAs(failure);
        verify(input).close();
    }

    @Test
    void listsTheOrganizationsInstalledStarters() {
        ListInstalledStarters.View view = new ListInstalledStarters.View("inventory", "1.0.0",
                Instant.parse("2026-10-06T10:00:00Z"), "alice", 2, null, false);
        when(installed.execute("acme")).thenReturn(List.of(view));

        var response = endpoint.listInstalledStarters("acme");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsExactly(mapper.toModel(view));
        verify(installed).execute("acme");
    }

    private static ImportReport report(boolean dryRun) {
        return new ImportReport(dryRun, dryRun ? ImportReport.Status.WOULD_APPLY : ImportReport.Status.APPLIED,
                "inventory", "1.0.0", List.of(), List.of());
    }

    @Test
    void anAppliedUpgradeIs200_andARefusedOneIs422WithTheReport() {
        var applied = new com.processpuzzle.starter.usecase.UpgradeReport(false, com.processpuzzle.starter.usecase.UpgradeReport.Status.APPLIED,
                "inventory", "1.0.0", "2.0.0", List.of(new com.processpuzzle.starter.usecase.UpgradeReport.Item("entity", "item",
                com.processpuzzle.starter.usecase.UpgradeReport.Action.KEEP_CUSTOMIZED, "changed")), List.of("rule"), List.of(),
                List.of(new com.processpuzzle.starter.usecase.UpgradeReport.MigrationStepInfo("entity", "item", "renameAttribute", "name")));
        when(upgrader.execute("acme", "inventory", "2.0.0", false, null)).thenReturn(applied);
        when(upgrader.execute("acme", "inventory", null, true, null)).thenReturn(com.processpuzzle.starter.usecase.UpgradeReport.rejected(
                true, "inventory", "1.0.0", null, List.of(new com.processpuzzle.starter.usecase.ImportReport.Error(null, "no newer version"))));

        var ok = endpoint.upgradeStarter("acme", "inventory", new com.processpuzzle.starter.model.UpgradeRequest().version("2.0.0"));
        var refused = endpoint.upgradeStarter("acme", "inventory", new com.processpuzzle.starter.model.UpgradeRequest().dryRun(true));

        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(ok.getBody().getItems()).singleElement().satisfies(item -> {
            assertThat(item.getAction()).isEqualTo(com.processpuzzle.starter.model.UpgradeReportItem.ActionEnum.KEEP_CUSTOMIZED);
            assertThat(item.getNote()).isEqualTo("changed");
        });
        assertThat(ok.getBody().getSkippedKinds()).containsExactly("rule");
        assertThat(ok.getBody().getMigrationSteps()).singleElement().satisfies(step -> {
            assertThat(step.getOperation()).isEqualTo("renameAttribute");
            assertThat(step.getKey()).isEqualTo("item");
            assertThat(step.getSubject()).isEqualTo("name");
        });
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(refused.getBody().getErrors()).singleElement().satisfies(error -> assertThat(error.getMessage()).isEqualTo("no newer version"));
    }

    @Test
    void anUpgradeWithoutABodyAsksForTheNextOfferedVersion() {
        when(upgrader.execute("acme", "inventory", null, false, null)).thenReturn(com.processpuzzle.starter.usecase.UpgradeReport.rejected(
                false, "inventory", "1.0.0", null, List.of()));

        endpoint.upgradeStarter("acme", "inventory", null);

        verify(upgrader).execute("acme", "inventory", null, false, null);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void anUninstallPassesTheDryRunFlagAndAnswersTheReport(Boolean dryRun) {
        var report = new com.processpuzzle.starter.usecase.ImportReport(Boolean.TRUE.equals(dryRun),
                Boolean.TRUE.equals(dryRun) ? com.processpuzzle.starter.usecase.ImportReport.Status.WOULD_APPLY
                        : com.processpuzzle.starter.usecase.ImportReport.Status.APPLIED,
                "inventory", "1.0.0", List.of(new com.processpuzzle.starter.usecase.ImportReport.Item("entity", "inv-item",
                        com.processpuzzle.starter.usecase.ImportReport.Action.DELETE)), List.of());
        when(uninstaller.execute("acme", "inventory", Boolean.TRUE.equals(dryRun))).thenReturn(report);

        var response = endpoint.uninstallStarter("acme", "inventory", dryRun);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getDryRun()).isEqualTo(Boolean.TRUE.equals(dryRun));
        assertThat(response.getBody().getItems()).singleElement().satisfies(item -> assertThat(item.getKey()).isEqualTo("inv-item"));
    }

    private static com.processpuzzle.starter.usecase.ExportBundle.Result exportResult() {
        com.processpuzzle.starter.usecase.ExportReport report = new com.processpuzzle.starter.usecase.ExportReport(
                "starter:inv", "inv", "0.1.4",
                List.of(new com.processpuzzle.starter.usecase.ExportReport.FileEntry("entities/inv-item.yaml", "entity")),
                List.of(new com.processpuzzle.starter.usecase.ExportReport.LeftOut("rule", "inv-new")),
                List.of("icon.svg"), List.of("heads up"));
        return new com.processpuzzle.starter.usecase.ExportBundle.Result(new byte[] {1, 2, 3}, "inv-0.1.4.zip", report);
    }

    @Test
    void theExportReportIsTheUseCasesReportInTheApiShape() {
        when(exporter.execute("acme", "starter:inv", "0.1.4")).thenReturn(exportResult());

        var response = endpoint.getExportReport("acme", "starter:inv", "0.1.4");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getScope()).isEqualTo("starter:inv");
        assertThat(response.getBody().getVersion()).isEqualTo("0.1.4");
        assertThat(response.getBody().getFiles()).singleElement().satisfies(file -> {
            assertThat(file.getPath()).isEqualTo("entities/inv-item.yaml");
            assertThat(file.getKind()).isEqualTo("entity");
        });
        assertThat(response.getBody().getNotReleased()).singleElement().satisfies(left -> assertThat(left.getKey()).isEqualTo("inv-new"));
        assertThat(response.getBody().getCarried()).containsExactly("icon.svg");
        assertThat(response.getBody().getWarnings()).containsExactly("heads up");
    }

    @Test
    void theExportIsAZipDownloadNamedAfterTheStarterAndVersion() throws IOException {
        when(exporter.execute("acme", "starter:inv", null)).thenReturn(exportResult());

        var response = endpoint.exportDefinitions("acme", "starter:inv", null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).hasToString("application/zip");
        assertThat(response.getHeaders().getContentDisposition().getFilename()).isEqualTo("inv-0.1.4.zip");
        assertThat(response.getHeaders().getContentDisposition().isAttachment()).isTrue();
        assertThat(response.getBody().getInputStream().readAllBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void importingDefinitionsPassesTheFlagsAndAnswersTheReportInTheApiShape() {
        var report = new com.processpuzzle.starter.usecase.DraftImportReport(true,
                com.processpuzzle.starter.usecase.DraftImportReport.Status.WOULD_APPLY, "organization",
                List.of(new com.processpuzzle.starter.usecase.DraftImportReport.Item("entity", "boat",
                        com.processpuzzle.starter.usecase.DraftImportReport.Action.KEEP_IN_USE, "a rule uses it")),
                List.of(new com.processpuzzle.starter.usecase.DraftImportReport.Pending("rule", "r1", "CHANGED")),
                List.of(new com.processpuzzle.starter.usecase.DraftImportReport.Problem("ERROR", "entity", "boat", "length", "lost")),
                1, List.of(), List.of("note"));
        when(draftImporter.execute(org.mockito.ArgumentMatchers.eq("acme"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(false))).thenReturn(report);
        MultipartFile file = new org.springframework.mock.web.MockMultipartFile("bundle", new byte[] {1});

        var response = endpoint.importDefinitions("acme", file, true, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        var body = response.getBody();
        assertThat(body.getStatus()).isEqualTo(com.processpuzzle.starter.model.DraftImportReport.StatusEnum.WOULD_APPLY);
        assertThat(body.getScope()).isEqualTo("organization");
        assertThat(body.getItems()).singleElement().satisfies(item -> {
            assertThat(item.getAction()).isEqualTo(com.processpuzzle.starter.model.DraftImportItem.ActionEnum.KEEP_IN_USE);
            assertThat(item.getNote()).isEqualTo("a rule uses it");
        });
        assertThat(body.getPendingDrafts()).singleElement().satisfies(pending ->
                assertThat(pending.getChange()).isEqualTo(com.processpuzzle.starter.model.DraftImportPending.ChangeEnum.CHANGED));
        assertThat(body.getReleaseProblems()).singleElement().satisfies(problem -> {
            assertThat(problem.getSeverity()).isEqualTo(com.processpuzzle.starter.model.DraftImportProblem.SeverityEnum.ERROR);
            assertThat(problem.getSubject()).isEqualTo("length");
        });
        assertThat(body.getMigrationSteps()).isEqualTo(1);
        assertThat(body.getWarnings()).containsExactly("note");
    }

    @Test
    void theExportCheckIsPassedToTheDryRunAndItsDifferencesAreAnswered() throws IOException {
        MultipartFile upload = mock(MultipartFile.class);
        InputStream input = mock(InputStream.class);
        when(upload.getInputStream()).thenReturn(input);
        ImportReport report = new ImportReport(true, ImportReport.Status.WOULD_APPLY, "inv", "0.1.4", List.of(), List.of(), List.of(),
                List.of(new ImportReport.Error("entities/item.yaml", "The entity 'item' is 3 in the file but 2 when exported.")));
        when(importer.execute("acme", input, true, null, null, true)).thenReturn(report);

        var response = endpoint.importBundle("acme", upload, true, true);

        assertThat(response.getBody().getExportDifferences()).singleElement().satisfies(difference -> {
            assertThat(difference.getFile()).isEqualTo("entities/item.yaml");
            assertThat(difference.getMessage()).contains("when exported");
        });
    }
}
