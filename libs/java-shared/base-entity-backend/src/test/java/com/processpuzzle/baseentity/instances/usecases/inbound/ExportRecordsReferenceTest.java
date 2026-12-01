package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.adapter.inbound.RecordsFile;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The reference and edge cases of the records export: what is written by key, and what is left out with a warning. */
class ExportRecordsReferenceTest {

    private static final String ORG = "acme";

    private final OrganizationGuard guard = mock(OrganizationGuard.class);
    private final EntityObjectScope scope = mock(EntityObjectScope.class);
    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final ExportRecordsUseCase exporter = new ExportRecordsUseCase(guard, scope, definitions);

    private final UUID classId = UUID.randomUUID();
    private final UUID otherClassId = UUID.randomUUID();

    private EntityDefinitionView boatClass;
    private EntityDefinitionView boat;
    private EntityDefinitionView note;
    private EntityDefinitionView address;

    @BeforeEach
    void setUp() {
        boatClass = new EntityDefinitionView("boat-class", false, List.of(attribute("name", null)), null, "boat-class", List.of(List.of("name")));
        boat = new EntityDefinitionView("boat", false, List.of(
                attribute("sailNumber", null),
                attribute("boatClass", "boat-class"),
                new EntityAttributeView("crew", ValueKindView.REFERENCE, true, false, "boat-class", false),
                attribute("lone", "note"),
                new EntityAttributeView("address", ValueKindView.TEXT, false, true, "address", false)),
                null, "boat", List.of(List.of("sailNumber")));
        note = new EntityDefinitionView("note", false, List.of(attribute("text", null)), null, "note", List.of());
        address = new EntityDefinitionView("address", true, List.of(attribute("city", null)), null, "address", List.of());
        when(definitions.findAll(ORG, Channel.RELEASED)).thenReturn(List.of(boat, note, boatClass, address));
        when(definitions.findByCode(ORG, "boat-class")).thenReturn(Optional.of(boatClass));
        when(definitions.findByCode(ORG, "note")).thenReturn(Optional.of(note));
        when(scope.find(ORG, "boat-class", classId)).thenReturn(Optional.of(stored(classId, "boat-class", Map.of("name", "470"))));
    }

    @Test
    void aListOfReferencesIsWrittenAsAListOfKeys() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat",
                Map.of("sailNumber", "G 1", "crew", List.of(classId.toString(), otherClassId.toString())))));
        when(scope.find(ORG, "boat-class", otherClassId)).thenReturn(Optional.of(stored(otherClassId, "boat-class", Map.of("name", "Finn"))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat"));

        List<Map<String, Object>> crew = listOf(RecordsFile.parse(exported.yaml()).getFirst().payload().get("crew"));
        assertThat(crew).hasSize(2);
        assertThat(RecordPlanner.refsOf(Map.of("crew", crew))).extracting(RecordPlanner.Ref::key)
                .containsExactly(Map.of("name", "470"), Map.of("name", "Finn"));
    }

    @Test
    void aValueThatIsNotAnIdIsLeftOutWithAWarning() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", "not-an-id"))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat"));

        assertThat(exported.warnings()).singleElement().satisfies(warning -> assertThat(warning).contains("'boatClass'"));
        assertThat(RecordsFile.parse(exported.yaml()).getFirst().payload()).doesNotContainKey("boatClass");
    }

    @Test
    void anEmptyReferenceIsLeftOutWithAWarning() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("sailNumber", "G 1");
        payload.put("boatClass", null);
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", payload)));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat"));

        assertThat(exported.warnings()).hasSize(1);
        assertThat(RecordsFile.parse(exported.yaml()).getFirst().payload()).doesNotContainKey("boatClass");
    }

    @Test
    void aReferenceToARecordThatIsGoneIsLeftOutWithAWarning() {
        UUID gone = UUID.randomUUID();
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", gone.toString()))));

        assertThat(exporter.export(ORG, Set.of("boat")).warnings()).hasSize(1);
    }

    @Test
    void aReferenceToARecordWithoutTheKeyAttributesIsLeftOutWithAWarning() {
        UUID keyless = UUID.randomUUID();
        when(scope.find(ORG, "boat-class", keyless)).thenReturn(Optional.of(stored(keyless, "boat-class", Map.of("colour", "red"))));
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", keyless.toString()))));

        assertThat(exporter.export(ORG, Set.of("boat")).warnings()).singleElement()
                .satisfies(warning -> assertThat(warning).contains("'boatClass'"));
    }

    @Test
    void aTargetWithoutAPayloadHasNoKeyAndIsLeftOutWithAWarning() {
        UUID empty = UUID.randomUUID();
        when(scope.find(ORG, "boat-class", empty)).thenReturn(Optional.of(stored(empty, "boat-class", null)));
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", empty.toString()))));

        assertThat(exporter.export(ORG, Set.of("boat")).warnings()).hasSize(1);
    }

    @Test
    void anEmbeddedComponentIsKeptAsItIsAndAnEmbeddedTypeIsNotAnExportOfItsOwn() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat",
                Map.of("sailNumber", "G 1", "address", Map.of("city", "Kiel")))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of());

        assertThat(RecordsFile.parse(exported.yaml()).getFirst().payload()).containsEntry("address", Map.of("city", "Kiel"));
        assertThat(exported.counts()).doesNotContainKey("address");
    }

    @Test
    void aTypeWithoutNaturalKeysKeepsItsRecordsInContentOrder() {
        when(scope.findAll(ORG, "note")).thenReturn(List.of(
                stored(UUID.randomUUID(), "note", Map.of("text", "b")),
                stored(UUID.randomUUID(), "note", Map.of("text", "a"))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("note"));

        assertThat(exported.counts()).containsEntry("note", 2);
        assertThat(RecordsFile.parse(exported.yaml())).extracting(record -> record.payload().get("text")).containsExactly("a", "b");
    }

    @Test
    void theFileOfAnExportIsTheSameWhateverOrderTheStoreReturnsTheRecordsIn() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(scope.findAll(ORG, "note")).thenReturn(List.of(stored(first, "note", Map.of("text", "x")), stored(second, "note", Map.of("text", "y"))));
        byte[] forward = exporter.export(ORG, Set.of("note")).yaml();
        when(scope.findAll(ORG, "note")).thenReturn(List.of(stored(second, "note", Map.of("text", "y")), stored(first, "note", Map.of("text", "x"))));

        assertThat(exporter.export(ORG, Set.of("note")).yaml()).isEqualTo(forward);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listOf(Object value) {
        return (List<Map<String, Object>>) value;
    }

    private static EntityAttributeView attribute(String code, String linkedType) {
        return new EntityAttributeView(code, linkedType == null ? ValueKindView.TEXT : ValueKindView.REFERENCE, false, false, linkedType, false);
    }

    private static EntityObject stored(UUID id, String code, Map<String, Object> payload) {
        return EntityObject.builder().id(id).entityDefinitionCode(code).payload(payload).build();
    }

}
