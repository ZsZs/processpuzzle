package com.processpuzzle.baseentity.instances.adapters.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.adapter.inbound.RecordsImporter;
import com.processpuzzle.baseentity.instances.usecases.inbound.ExportRecordsUseCase;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Action;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Item;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Mode;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Report;
import com.processpuzzle.baseentity.model.RecordsImportItem;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class RecordsEndpointTest {

    private static final String ORG = "acme";
    private static final byte[] FILE = "entities: []\n".getBytes(StandardCharsets.UTF_8);

    private final ExportRecordsUseCase exporter = mock(ExportRecordsUseCase.class);
    private final RecordsImporter importer = mock(RecordsImporter.class);
    private final RecordsEndpoint endpoint = new RecordsEndpoint(exporter, importer);

    @Test
    void theReportCountsTheTypesAndNamesTheCodesAskedFor() {
        when(exporter.export(ORG, Set.of("boat", "boat-class")))
                .thenReturn(new ExportRecordsUseCase.Exported(FILE, Map.of("boat", 2, "boat-class", 1), List.of("a warning")));

        var response = endpoint.exportRecordsReport(ORG, " boat, boat-class ,");

        assertThat(response.getBody().getCounts()).containsEntry("boat", 2).containsEntry("boat-class", 1);
        assertThat(response.getBody().getWarnings()).containsExactly("a warning");
    }

    @Test
    void theFileIsServedAsAnAttachmentNamedRecordsYaml() throws IOException {
        when(exporter.export(ORG, Set.of())).thenReturn(new ExportRecordsUseCase.Exported(FILE, Map.of(), List.of()));

        var response = endpoint.exportRecords(ORG, null);

        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("records.yaml");
        assertThat(response.getHeaders().getContentType()).hasToString("application/x-yaml");
        assertThat(response.getBody().getInputStream().readAllBytes()).isEqualTo(FILE);
    }

    @Test
    void theImportPassesTheModeAndTheDryRunFlagOn() {
        Report report = new Report(true, List.of(new Item(0, "boat-class", Action.UPDATED, "id-1", "")));
        when(importer.execute(eq(ORG), any(), eq(Mode.UPSERT), eq(true))).thenReturn(report);
        MultipartFile file = new MockMultipartFile("file", "records.yaml", null, FILE);

        var response = endpoint.importRecords(ORG, file, "upsert", true);

        assertThat(response.getBody().getUpdated()).isEqualTo(1);
        assertThat(response.getBody().getDryRun()).isTrue();
        assertThat(response.getBody().getItems()).singleElement()
                .satisfies(item -> assertThat(item.getAction()).isEqualTo(RecordsImportItem.ActionEnum.UPDATED));
    }

    @Test
    void anImportWithoutModeOrFlagIsAnAddThatWritesForReal() {
        Report report = new Report(false, List.of(new Item(0, "boat-class", Action.CREATED, "id-1", "")));
        when(importer.execute(eq(ORG), any(), eq(Mode.ADD), eq(false))).thenReturn(report);

        var response = endpoint.importRecords(ORG, new MockMultipartFile("file", FILE), null, null);

        assertThat(response.getBody().getCreated()).isEqualTo(1);
        verify(importer).execute(eq(ORG), any(), eq(Mode.ADD), eq(false));
    }

    @Test
    void aFileThatCannotBeReadIsAnUncheckedFailure() throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.getBytes()).thenThrow(new IOException("disk gone"));

        assertThatThrownBy(() -> endpoint.importRecords(ORG, file, "add", false)).isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void everyActionAndModeIsMappedToItsApiName() {
        Report report = new Report(false, List.of(
                new Item(0, "a", Action.CREATED, "1", ""), new Item(1, "a", Action.UPDATED, "2", ""),
                new Item(2, "a", Action.ALREADY_PRESENT, "3", "same"), new Item(3, "a", Action.REJECTED, null, "no")));

        var model = RecordsEndpoint.toModel(LoadRecordsUseCase.Mode.ADD, report);

        assertThat(model.getMode().getValue()).isEqualTo("add");
        assertThat(model.getItems()).extracting(RecordsImportItem::getAction).containsExactly(
                RecordsImportItem.ActionEnum.CREATED, RecordsImportItem.ActionEnum.UPDATED,
                RecordsImportItem.ActionEnum.ALREADY_PRESENT, RecordsImportItem.ActionEnum.REJECTED);
        assertThat(model.getRejected()).isEqualTo(1);
    }
}
