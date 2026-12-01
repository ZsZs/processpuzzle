package com.processpuzzle.baseentity.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.instances.adapters.inbound.RecordsEndpoint;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Action;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Item;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Mode;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Report;
import com.processpuzzle.baseentity.model.RecordsImportItem;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class RecordsImporterTest {

    private static final String ORG = "acme";
    private static final byte[] FILE = "entities:\n  - entityDefinitionCode: boat-class\n    payload:\n      name: '470'\n".getBytes(StandardCharsets.UTF_8);

    private final OrganizationGuard guard = mock(OrganizationGuard.class);
    private final LoadRecordsUseCase loader = mock(LoadRecordsUseCase.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private TransactionStatus status;
    private RecordsImporter importer;

    @BeforeEach
    void setUp() {
        status = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any())).thenReturn(status);
        importer = new RecordsImporter(guard, loader, transactionManager);
    }

    @Test
    void loadsTheFileInTheModeAskedFor() {
        Report report = new Report(false, List.of(new Item(0, "boat-class", Action.UPDATED, "id-1", "")));
        when(loader.load(eq(ORG), any(), eq(Mode.UPSERT), eq(false))).thenReturn(report);

        assertThat(importer.execute(ORG, FILE, Mode.UPSERT, false)).isSameAs(report);

        verify(transactionManager).commit(status);
    }

    @Test
    void aRefusedRecordKeepsNothingAndCarriesTheReportOfEveryRecord() {
        Report report = new Report(false, List.of(new Item(0, "boat-class", Action.CREATED, "id-1", ""),
                new Item(1, "boat", Action.REJECTED, null, "refers to a 'boat-class' that does not exist")));
        when(loader.load(eq(ORG), any(), eq(Mode.ADD), eq(false))).thenReturn(report);

        assertThatThrownBy(() -> importer.execute(ORG, FILE, Mode.ADD, false)).isInstanceOfSatisfying(RecordsRefusedException.class, e -> {
            assertThat(e.getReport()).isSameAs(report);
            assertThat(e.getMessage()).contains("1 record(s)");
        });
        assertThat(status.isRollbackOnly()).isTrue();
    }

    @Test
    void aDryRunReturnsTheReportEvenWhenRecordsWouldBeRefused() {
        Report report = new Report(true, List.of(new Item(0, "boat", Action.REJECTED, null, "no")));
        when(loader.load(eq(ORG), any(), eq(Mode.ADD), eq(true))).thenReturn(report);

        assertThat(importer.execute(ORG, FILE, Mode.ADD, true).hasRejected()).isTrue();
    }

    @Test
    void aFileThatIsNotARecordsFileIsABadRequest() {
        byte[] broken = "not: [valid".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> importer.execute(ORG, broken, Mode.ADD, false)).isInstanceOf(IllegalArgumentException.class);
        verify(loader, never()).load(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void onlyAnAdministratorMayImport() {
        doThrow(new OrganizationAccessDeniedException(ORG)).when(guard).requireAdministration(ORG);

        assertThatThrownBy(() -> importer.execute(ORG, FILE, Mode.ADD, false)).isInstanceOf(OrganizationAccessDeniedException.class);
        verify(loader, never()).load(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void theReportIsMappedToTheApiShapeWithCountsAndActions() {
        Report report = new Report(true, List.of(new Item(0, "boat-class", Action.CREATED, "a", ""),
                new Item(1, "boat-class", Action.ALREADY_PRESENT, "b", "same"), new Item(2, "boat", Action.REJECTED, null, "no")));

        var model = RecordsEndpoint.toModel(Mode.UPSERT, report);

        assertThat(model.getMode().getValue()).isEqualTo("upsert");
        assertThat(model.getCreated()).isEqualTo(1);
        assertThat(model.getAlreadyPresent()).isEqualTo(1);
        assertThat(model.getRejected()).isEqualTo(1);
        assertThat(model.getItems()).extracting(RecordsImportItem::getAction).containsExactly(
                RecordsImportItem.ActionEnum.CREATED, RecordsImportItem.ActionEnum.ALREADY_PRESENT, RecordsImportItem.ActionEnum.REJECTED);
    }
}
