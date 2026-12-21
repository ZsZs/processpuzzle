package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort.CreateInitializationView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class EntityCreateInitializersTest {

    private static final String ORG = "acme";
    private static final UUID REGISTRATION_ID = UUID.randomUUID();
    private static final UUID SAILOR_ID = UUID.randomUUID();
    private static final UUID RACE_ID = UUID.randomUUID();

    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final EntityObjectScope scope = mock(EntityObjectScope.class);

    /** race → laps (embedded) → participants (embedded) → registration (reference); only a lap is initialized. */
    @BeforeEach
    void setUp() {
        when(definitions.findByCode(ORG, "race")).thenReturn(Optional.of(new EntityDefinitionView("race", false, List.of(
            reference("registrations", true, "registration", false),
            reference("laps", true, "lap", true)))));
        when(definitions.findByCode(ORG, "lap")).thenReturn(Optional.of(new EntityDefinitionView("lap", true, List.of(
            new EntityAttributeView("index", ValueKindView.NUMBER, false, false, null, false),
            reference("participants", true, "participant", true)))));
        when(definitions.findByCode(ORG, "participant")).thenReturn(Optional.of(new EntityDefinitionView("participant", true, List.of(
            reference("registration", false, "registration", false),
            reference("coach", false, "sailor", false),
            new EntityAttributeView("boat", ValueKindView.TEXT, false, false, null, false)))));
        when(definitions.findByCode(ORG, "registration")).thenReturn(Optional.of(new EntityDefinitionView("registration", false, List.of(
            reference("race", false, "race", false),
            reference("skipper", false, "sailor", false),
            new EntityAttributeView("boat", ValueKindView.TEXT, false, false, null, false)))));
        when(definitions.onCreateInitializations(anyString(), anyString())).thenReturn(List.of());
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("registrations", "participants")));
    }

    @Test
    void aNewEmbeddedItemIsInitializedFromTheRecordThatHoldsIt() {
        Map<String, Object> race = Map.of("registrations", List.of(REGISTRATION_ID.toString()),
            "laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", null, race, null, definitions, scope);

        assertThat(((Map<?, ?>) ((List<?>) result.get("laps")).get(0)).get("participants"))
            .isEqualTo(List.of(Map.of("registration", REGISTRATION_ID.toString())));
    }

    @Test
    void anExistingEmbeddedItemKeepsWhatItHas() {
        UUID lapId = UUID.randomUUID();
        Map<String, Object> storedLap = Map.of("id", lapId.toString(), "itemVersion", 1,
            "participants", List.of(Map.of("id", "p1", "registration", REGISTRATION_ID.toString())));
        Map<String, Object> submittedLap = Map.of("id", lapId.toString(), "itemVersion", 1, "index", 1,
            "participants", List.of(Map.of("id", "p1", "registration", REGISTRATION_ID.toString())));
        Map<String, Object> race = Map.of("registrations", List.of(), "laps", List.of(submittedLap));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", null, race,
            Map.of("laps", List.of(storedLap)), definitions, scope);

        assertThat(((Map<?, ?>) ((List<?>) result.get("laps")).get(0)).get("participants"))
            .isEqualTo(List.of(Map.of("id", "p1", "registration", REGISTRATION_ID.toString())));
    }

    @Test
    void aSourceThatIsNotAnObjectIdIsRejected() {
        when(definitions.findByCode(ORG, "order")).thenReturn(Optional.of(new EntityDefinitionView("order", false, List.of(
            reference("race", false, "race", false)))));
        when(definitions.onCreateInitializations(ORG, "order"))
            .thenReturn(List.of(new CreateInitializationView("race.registrations", "race")));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "order", null, Map.of("race", "missing"), null, definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("not an object id");
    }

    @Test
    void anInverseSourceCollectsTheRecordsThatReferenceTheRoot() {
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:registration.race", "participants")));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build(),
            EntityObject.builder().id(UUID.randomUUID()).payload(Map.of("race", UUID.randomUUID().toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(((Map<?, ?>) ((List<?>) result.get("laps")).get(0)).get("participants"))
            .isEqualTo(List.of(Map.of("registration", REGISTRATION_ID.toString())));
    }

    @Test
    void anInverseSourceOfARecordBeingCreatedIsEmpty() {
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:registration.race", "participants")));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", null, race, null, definitions, scope);

        assertThat(((Map<?, ?>) ((List<?>) result.get("laps")).get(0)).get("participants")).isEqualTo(List.of());
    }

    @Test
    void anInverseSourceOfAnEmbeddedTypeIsRejected() {
        when(definitions.findByCode(ORG, "participant")).thenReturn(Optional.of(new EntityDefinitionView("participant", true, List.of(
            reference("race", false, "race", false)))));
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:participant.race", "participants")));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("is embedded");
    }

    @Test
    void aMapFillsEachItemFromItsRecord() {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id", "boat", "boat"))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "boat", "Blue Moon")).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "boat", "Blue Moon")).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString(), "boat", "Blue Moon")));
    }

    @Test
    void aMapCopiesAValueFromAReferencedRecordSnapshot() {
        UUID boatId = UUID.randomUUID();
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id", "sailNumber", "boat.sailNumber"))));
        when(definitions.findByCode(ORG, "participant")).thenReturn(Optional.of(new EntityDefinitionView("participant", true, List.of(
            reference("registration", false, "registration", false),
            new EntityAttributeView("sailNumber", ValueKindView.TEXT, false, false, null, false)))));
        when(definitions.findByCode(ORG, "registration")).thenReturn(Optional.of(new EntityDefinitionView("registration", false, List.of(
            reference("race", false, "race", false),
            reference("boat", false, "boat", false)))));
        when(definitions.findByCode(ORG, "boat")).thenReturn(Optional.of(new EntityDefinitionView("boat", false, List.of(
            new EntityAttributeView("sailNumber", ValueKindView.TEXT, false, false, null, false)))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "boat", boatId.toString(),
                "boat$snapshot", Map.of("sailNumber", "USA 42"))).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString(), "sailNumber", "USA 42")));
    }

    @Test
    void aMapFallsBackToTheReferencedRecordWhenItsSnapshotOmitsTheValue() {
        UUID boatId = UUID.randomUUID();
        configureSailNumberMapping(Map.of("race", RACE_ID.toString(), "boat", boatId.toString(), "boat$snapshot", Map.of("name", "Blue Moon")));
        when(scope.find(ORG, "boat", boatId)).thenReturn(Optional.of(
            EntityObject.builder().id(boatId).payload(Map.of("sailNumber", "USA 42")).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString(), "sailNumber", "USA 42")));
    }

    @Test
    void aMapLeavesOutAValueWhenItsIntermediateReferenceIsNull() {
        configureSailNumberMapping(Map.of("race", RACE_ID.toString()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString())));
    }

    @Test
    void aMapRejectsAReferencedRecordThatCannotBeResolved() {
        UUID boatId = UUID.randomUUID();
        configureSailNumberMapping(Map.of("race", RACE_ID.toString(), "boat", boatId.toString()));
        when(scope.find(ORG, "boat", boatId)).thenReturn(Optional.empty());
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("referenced '%s' of type 'boat' was not found".formatted(boatId));
    }

    @Test
    void aMapCannotTraverseAMultiValuedReference() {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("boat", "boats.sailNumber"))));
        when(definitions.findByCode(ORG, "registration")).thenReturn(Optional.of(new EntityDefinitionView("registration", false, List.of(
            reference("race", false, "race", false),
            reference("boats", true, "boat", false)))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("must be a single-valued reference");
    }

    @Test
    void aNewEmbeddedItemIsInitializedWhenItsIdIsNotInTheStoredCollection() {
        Map<String, Object> race = Map.of("registrations", List.of(REGISTRATION_ID.toString()),
            "laps", List.of(Map.of("id", "new-lap", "index", 1)));
        Map<String, Object> stored = Map.of("laps", List.of("not an item", Map.of("id", "old-lap", "index", 1,
            "participants", List.of(Map.of("registration", REGISTRATION_ID.toString())))));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", null, race, stored, definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString())));
    }

    @Test
    void nonObjectEmbeddedItemsArePreserved() {
        Map<String, Object> race = Map.of("laps", List.of("unexpected item"));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", null, race, null, definitions, scope);

        assertThat(result).containsEntry("laps", List.of("unexpected item"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstLap(Map<String, Object> result) {
        return (Map<String, Object>) ((List<?>) result.get("laps")).get(0);
    }

    static Stream<Arguments> mapsThatDoNotFit() {
        return Stream.of(
            Arguments.of(Map.of("boat", "$id"), "takes the id"),
            Arguments.of(Map.of("coach", "$id"), "takes the id"),
            Arguments.of(Map.of("coach", "race"), "same kind of value"),
            Arguments.of(Map.of("boat", "race"), "same kind of value"),
            Arguments.of(Map.of("boat", "boat..sailNumber"), "valid attribute path"),
            Arguments.of(Map.of("boat", "boat.sailNumber"), "single-valued reference"),
            Arguments.of(Map.of("boat", "sail"), "maps from"),
            Arguments.of(Map.of("sail", "boat"), "does not have"));
    }

    @ParameterizedTest
    @MethodSource("mapsThatDoNotFit")
    void aMapThatDoesNotFitBothDefinitionsIsRejected(Map<String, String> map, String message) {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", map)));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining(message);
    }

    @Test
    void aMapCopiesAReferenceOfTheSameType() {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("coach", "skipper"))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "skipper", SAILOR_ID.toString())).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "skipper", SAILOR_ID.toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("coach", SAILOR_ID.toString())));
    }

    @Test
    void theSnapshotOfAMappedRecordIsKeptOnTheItem() {
        when(definitions.snapshotsOf(ORG, "participant")).thenReturn(Map.of("registration",
            new EntityDefinitionLookupPort.SnapshotView("registration", List.of("boat"))));
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id"))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "boat", "Blue Moon")).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString(), "boat", "Blue Moon")).build()));
        when(scope.findSnapshotPayload(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(Map.of("boat", "Blue Moon")));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        assertThat(firstLap(result)).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString(),
            "registration$snapshot", Map.of("boat", "Blue Moon"))));
    }

    @Test
    void aMapFromAnUnknownRecordTypeIsRejected() {
        when(definitions.findByCode(ORG, "race")).thenReturn(Optional.of(new EntityDefinitionView("race", false, List.of(
            reference("registrations", true, "ghost", false), reference("laps", true, "lap", true)))));
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("registrations",
            "participants", Map.of("registration", "$id"))));
        Map<String, Object> race = Map.of("registrations", List.of(REGISTRATION_ID.toString()), "laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("'ghost' was not found");
    }

    @Test
    void aRecordThatIsNotVisibleCannotBeMapped() {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id"))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.empty());
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("was not found");
    }

    @Test
    void aNullRecordValueIsLeftOutOfTheItem() {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id", "boat", "boat"))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        Map<String, Object> lap = firstLap(result);
        assertThat(lap).containsEntry("participants", List.of(Map.of("registration", REGISTRATION_ID.toString())));
    }


    @Test
    void anInverseSourceOfAnUnknownEntityIsRejected() {
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:unknown.race", "participants")));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("was not found");
    }

    @Test
    void anInverseSourceCannotFillASingleValuedTarget() {
        when(definitions.findByCode(ORG, "lap")).thenReturn(Optional.of(new EntityDefinitionView("lap", true, List.of(
            reference("registration", false, "registration", false)))));
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:registration.race", "registration")));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1)));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("single-valued");
    }

    @Test
    void theReferencingRecordsAreScannedOncePerSave() {
        when(definitions.onCreateInitializations(ORG, "lap"))
            .thenReturn(List.of(new CreateInitializationView("inverse:registration.race", "participants")));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        Map<String, Object> race = Map.of("laps", List.of(Map.of("index", 1), Map.of("index", 2)));

        EntityCreateInitializers.apply(ORG, "race", RACE_ID, race, Map.of(), definitions, scope);

        verify(scope, times(1)).findAll(ORG, "registration");
    }

    private static EntityAttributeView reference(String code, boolean multi, String linkedType, boolean embedded) {
        return new EntityAttributeView(code, ValueKindView.REFERENCE, multi, embedded, linkedType, false);
    }

    private void configureSailNumberMapping(Map<String, Object> registrationPayload) {
        when(definitions.onCreateInitializations(ORG, "lap")).thenReturn(List.of(new CreateInitializationView("inverse:registration.race",
            "participants", Map.of("registration", "$id", "sailNumber", "boat.sailNumber"))));
        when(definitions.findByCode(ORG, "participant")).thenReturn(Optional.of(new EntityDefinitionView("participant", true, List.of(
            reference("registration", false, "registration", false),
            new EntityAttributeView("sailNumber", ValueKindView.TEXT, false, false, null, false)))));
        when(definitions.findByCode(ORG, "registration")).thenReturn(Optional.of(new EntityDefinitionView("registration", false, List.of(
            reference("race", false, "race", false),
            reference("boat", false, "boat", false)))));
        when(definitions.findByCode(ORG, "boat")).thenReturn(Optional.of(new EntityDefinitionView("boat", false, List.of(
            new EntityAttributeView("sailNumber", ValueKindView.TEXT, false, false, null, false)))));
        when(scope.findAll(ORG, "registration")).thenReturn(List.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(Map.of("race", RACE_ID.toString())).build()));
        when(scope.find(ORG, "registration", REGISTRATION_ID)).thenReturn(Optional.of(
            EntityObject.builder().id(REGISTRATION_ID).payload(registrationPayload).build()));
    }
}
