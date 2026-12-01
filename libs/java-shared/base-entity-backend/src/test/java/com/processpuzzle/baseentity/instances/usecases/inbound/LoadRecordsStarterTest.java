package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.Action;
import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase.StarterOutcome;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.core.definition.RecordState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** A starter's records: refreshed while the organization has left them as the starter wrote them, kept once it changed them. */
class LoadRecordsStarterTest {

    private static final String ORG = "acme";
    private static final String CODE = "boat-class";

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
        when(definitions.findByCode(ORG, CODE)).thenReturn(Optional.of(new EntityDefinitionView(CODE, false, List.of(), null, CODE,
                List.of(List.of("name")))));
    }

    @Test
    void aRecordTheStarterWroteAndTheOrganizationLeftIsRefreshedAndRecordedAgain() {
        EntityObject stored = stored(Map.of("name", "470", "yardstick", 100));
        when(scope.findAll(ORG, CODE)).thenReturn(List.of(stored));
        EntityObject refreshed = stored(Map.of("name", "470", "yardstick", 103));
        when(update.update(eq(ORG), eq(CODE), eq(stored.getId()), any(), any())).thenReturn(refreshed);
        Map<String, String> baseline = Map.of(keyOf("470"), LoadRecordsUseCase.fingerprintOf(stored.getPayload()));

        StarterOutcome outcome = useCase.loadFor(ORG, List.of(new RecordInput(CODE, Map.of("name", "470", "yardstick", 103))), baseline, false);

        assertThat(outcome.report().items().getFirst().action()).isEqualTo(Action.UPDATED);
        assertThat(outcome.owned()).containsExactly(new RecordState(keyOf("470"), LoadRecordsUseCase.fingerprintOf(refreshed.getPayload())));
    }

    @Test
    void aRecordTheOrganizationChangedIsKeptAndItsRecordedFingerprintStaysAsItWas() {
        EntityObject stored = stored(Map.of("name", "470", "yardstick", 999));
        when(scope.findAll(ORG, CODE)).thenReturn(List.of(stored));
        Map<String, String> baseline = Map.of(keyOf("470"), "the fingerprint the starter wrote before");

        StarterOutcome outcome = useCase.loadFor(ORG, List.of(new RecordInput(CODE, Map.of("name", "470", "yardstick", 103))), baseline, false);

        assertThat(outcome.report().items().getFirst().action()).isEqualTo(Action.KEPT);
        assertThat(outcome.report().items().getFirst().detail()).contains("changed by the organization");
        assertThat(outcome.owned()).isEmpty();
        verify(update, never()).update(anyString(), anyString(), any(), any(), any());
    }

    @Test
    void aRecordTheStarterNeverWroteIsTheOrganizationsOwnAndIsLeftAlone() {
        when(scope.findAll(ORG, CODE)).thenReturn(List.of(stored(Map.of("name", "470", "yardstick", 999))));

        StarterOutcome outcome = useCase.loadFor(ORG, List.of(new RecordInput(CODE, Map.of("name", "470", "yardstick", 103))), Map.of(), false);

        assertThat(outcome.report().items().getFirst().action()).isEqualTo(Action.ALREADY_PRESENT);
        assertThat(outcome.owned()).isEmpty();
        verify(update, never()).update(anyString(), anyString(), any(), any(), any());
    }

    @Test
    void aNewRecordIsCreatedAndOwnedByTheStarter() {
        EntityObject created = stored(Map.of("name", "Finn", "yardstick", 0));
        when(scope.findAll(ORG, CODE)).thenReturn(List.of());
        when(create.create(eq(ORG), eq(CODE), any())).thenReturn(created);

        StarterOutcome outcome = useCase.loadFor(ORG, List.of(new RecordInput(CODE, Map.of("name", "Finn"))), Map.of(), false);

        assertThat(outcome.report().items().getFirst().action()).isEqualTo(Action.CREATED);
        assertThat(outcome.owned()).containsExactly(new RecordState(keyOf("Finn"), LoadRecordsUseCase.fingerprintOf(created.getPayload())));
    }

    @Test
    void aRecordThatAlreadyMatchesWhatTheStarterWroteIsOwnedButNotWrittenAgain() {
        EntityObject stored = stored(Map.of("name", "470", "yardstick", 103));
        when(scope.findAll(ORG, CODE)).thenReturn(List.of(stored));
        Map<String, String> baseline = Map.of(keyOf("470"), LoadRecordsUseCase.fingerprintOf(stored.getPayload()));

        StarterOutcome outcome = useCase.loadFor(ORG, List.of(new RecordInput(CODE, Map.of("name", "470", "yardstick", 103))), baseline, false);

        assertThat(outcome.report().items().getFirst().action()).isEqualTo(Action.ALREADY_PRESENT);
        assertThat(outcome.owned()).containsExactly(new RecordState(keyOf("470"), LoadRecordsUseCase.fingerprintOf(stored.getPayload())));
        verify(update, never()).update(anyString(), anyString(), any(), any(), any());
    }

    @Test
    void theFingerprintDescribesThePayloadAndNotItsOrder() {
        Map<String, Object> first = new java.util.LinkedHashMap<>();
        first.put("name", "470");
        first.put("yardstick", 103);
        Map<String, Object> second = new java.util.LinkedHashMap<>();
        second.put("yardstick", 103);
        second.put("name", "470");

        assertThat(LoadRecordsUseCase.fingerprintOf(first)).isEqualTo(LoadRecordsUseCase.fingerprintOf(second));
        assertThat(LoadRecordsUseCase.fingerprintOf(first)).isNotEqualTo(LoadRecordsUseCase.fingerprintOf(Map.of("name", "470", "yardstick", 104)));
        assertThat(LoadRecordsUseCase.fingerprintOf(first)).hasSize(64);
    }

    private static String keyOf(String name) {
        return RecordPlanner.keyOf(CODE, List.of("name"), Map.of("name", name)).orElseThrow();
    }

    private static EntityObject stored(Map<String, Object> payload) {
        return EntityObject.builder().id(UUID.randomUUID()).entityDefinitionCode(CODE).payload(payload).build();
    }
}
