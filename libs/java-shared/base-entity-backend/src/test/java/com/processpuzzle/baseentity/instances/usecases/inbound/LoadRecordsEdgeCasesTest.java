package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Action;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Mode;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Report;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** The edge cases of the load: refused references, retired records, and an upsert with no update port. */
class LoadRecordsEdgeCasesTest {

    private static final String ORG = "acme";

    private final EntityObjectScope scope = mock(EntityObjectScope.class);
    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final CreateEntityInstanceUseCase create = mock(CreateEntityInstanceUseCase.class);
    private final UpdateEntityInstanceUseCase update = mock(UpdateEntityInstanceUseCase.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private LoadRecordsUseCase useCase;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        useCase = new LoadRecordsUseCase(scope, definitions, create, update, transactionManager);
        when(definitions.findByCode(ORG, "boat-class")).thenReturn(Optional.of(definition("boat-class", List.of(List.of("name")))));
        when(definitions.findByCode(ORG, "boat")).thenReturn(Optional.of(definition("boat", List.of(List.of("sailNumber")))));
    }

    @Test
    void aMalformedReferenceRefusesTheRecordInsteadOfBeingStoredAsText() {
        Report report = useCase.load(ORG, List.of(new RecordInput("boat",
                Map.of("sailNumber", "G 1", "boatClass", Map.of(RecordPlanner.REF, "not-a-reference")))), false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.REJECTED);
        verify(create, never()).create(anyString(), anyString(), any());
    }

    @Test
    void aReferenceToARecordOfTheBatchThatWasRefusedIsRefusedToo() {
        when(create.create(eq(ORG), eq("boat-class"), any())).thenThrow(new ConflictException("name taken"));

        Report report = useCase.load(ORG, List.of(
                new RecordInput("boat-class", Map.of("name", "470")),
                new RecordInput("boat", Map.of("sailNumber", "G 1", "boatClass", byName("470")))), false);

        assertThat(report.items().get(0).action()).isEqualTo(Action.REJECTED);
        assertThat(report.items().get(1).action()).isEqualTo(Action.REJECTED);
        assertThat(report.items().get(1).detail()).contains("was not loaded");
    }

    @Test
    void aRetiredRecordDoesNotCountAsAlreadyPresent() {
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(retired("boat-class", Map.of("name", "470"))));
        when(create.create(eq(ORG), eq("boat-class"), any())).thenReturn(stored("boat-class", Map.of("name", "470")));

        Report report = useCase.load(ORG, List.of(new RecordInput("boat-class", Map.of("name", "470"))), false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.CREATED);
    }

    @Test
    void aRetiredRecordIsNotAReferenceTarget() {
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(retired("boat-class", Map.of("name", "470"))));

        Report report = useCase.load(ORG, List.of(new RecordInput("boat", Map.of("sailNumber", "G 1", "boatClass", byName("470")))), false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.REJECTED);
        assertThat(report.items().getFirst().detail()).contains("does not exist");
    }

    @Test
    void upsertWithoutAnUpdatePortRefusesTheRecordThatWouldChange() {
        LoadRecordsUseCase addOnly = new LoadRecordsUseCase(scope, definitions, create, transactionManager);
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(stored("boat-class", Map.of("name", "470", "crew", 2))));

        Report report = addOnly.load(ORG, List.of(new RecordInput("boat-class", Map.of("name", "470", "crew", 3))), Mode.UPSERT, false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.REJECTED);
        assertThat(report.items().getFirst().detail()).contains("cannot update records");
    }

    @Test
    void upsertUpdatesTheStoredRecordThroughTheUpdateUseCase() {
        EntityObject stored = stored("boat-class", Map.of("name", "470", "crew", 2));
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(stored));
        when(update.update(eq(ORG), eq("boat-class"), eq(stored.getId()), any(), any())).thenReturn(stored);

        Report report = useCase.load(ORG, List.of(new RecordInput("boat-class", Map.of("name", "470", "crew", 5))), Mode.UPSERT, false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.UPDATED);
        verify(update).update(eq(ORG), eq("boat-class"), eq(stored.getId()), any(), eq(Map.of("name", "470", "crew", 5)));
    }

    @Test
    void addLeavesTheRecordAloneEvenWithAnUpdatePort() {
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(stored("boat-class", Map.of("name", "470", "crew", 2))));

        Report report = useCase.load(ORG, List.of(new RecordInput("boat-class", Map.of("name", "470", "crew", 9))), Mode.ADD, false);

        assertThat(report.items().getFirst().action()).isEqualTo(Action.ALREADY_PRESENT);
        verify(update, never()).update(anyString(), anyString(), any(), any(), any());
    }

    private static Map<String, Object> byName(String name) {
        return Map.of(RecordPlanner.REF, Map.of("entity", "boat-class", "key", Map.of("name", name)));
    }

    private static EntityDefinitionView definition(String code, List<List<String>> identifiers) {
        return new EntityDefinitionView(code, false, List.of(), null, code, identifiers);
    }

    private static EntityObject stored(String code, Map<String, Object> payload) {
        return EntityObject.builder().id(UUID.randomUUID()).entityDefinitionCode(code).payload(payload).build();
    }

    private static EntityObject retired(String code, Map<String, Object> payload) {
        return EntityObject.builder().id(UUID.randomUUID()).entityDefinitionCode(code).payload(payload)
                .retiredAt(java.time.Instant.now()).build();
    }
}
