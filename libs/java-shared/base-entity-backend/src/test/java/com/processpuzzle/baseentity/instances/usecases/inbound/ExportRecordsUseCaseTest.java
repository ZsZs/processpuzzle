package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.adapter.inbound.RecordsFile;
import com.processpuzzle.baseentity.common.NotFoundException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExportRecordsUseCaseTest {

    private static final String ORG = "acme";

    private final OrganizationGuard guard = mock(OrganizationGuard.class);
    private final EntityObjectScope scope = mock(EntityObjectScope.class);
    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final ExportRecordsUseCase exporter = new ExportRecordsUseCase(guard, scope, definitions);

    private final UUID classId = UUID.randomUUID();
    private final UUID loneId = UUID.randomUUID();

    private EntityDefinitionView boatClass;
    private EntityDefinitionView boat;
    private EntityDefinitionView note;

    @BeforeEach
    void setUp() {
        boatClass = new EntityDefinitionView("boat-class", false, List.of(attribute("name", null)), null, "boat-class", List.of(List.of("name")));
        boat = new EntityDefinitionView("boat", false, List.of(attribute("sailNumber", null), attribute("boatClass", "boat-class"),
                attribute("lone", "note")), null, "boat", List.of(List.of("sailNumber")));
        note = new EntityDefinitionView("note", false, List.of(attribute("text", null)), null, "note", List.of());
        when(definitions.findAll(ORG, Channel.RELEASED)).thenReturn(List.of(boat, note, boatClass));
        when(definitions.findByCode(ORG, "boat-class")).thenReturn(java.util.Optional.of(boatClass));
        when(definitions.findByCode(ORG, "note")).thenReturn(java.util.Optional.of(note));
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(stored(classId, "boat-class", Map.of("name", "470"))));
        when(scope.find(ORG, "boat-class", classId)).thenReturn(java.util.Optional.of(stored(classId, "boat-class", Map.of("name", "470"))));
        when(scope.find(ORG, "note", loneId)).thenReturn(java.util.Optional.of(stored(loneId, "note", Map.of("text", "hello"))));
    }

    @Test
    void aReferenceIsWrittenByTheNaturalKeyOfItsTargetAndTheFileReadsBackThroughTheLoadersFormat() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", classId.toString()))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat", "boat-class"));

        assertThat(exported.counts()).containsExactly(Map.entry("boat", 1), Map.entry("boat-class", 1));
        assertThat(exported.warnings()).isEmpty();
        List<RecordInput> read = RecordsFile.parse(exported.yaml());
        assertThat(read).extracting(RecordInput::code).containsExactly("boat", "boat-class");
        RecordPlanner.Ref ref = RecordPlanner.refsOf(read.getFirst().payload()).getFirst();
        assertThat(ref.entity()).isEqualTo("boat-class");
        assertThat(ref.key()).isEqualTo(Map.of("name", "470"));
        assertThat(new String(exported.yaml(), StandardCharsets.UTF_8)).doesNotContain(classId.toString());
    }

    @Test
    void theSameRecordsAlwaysGiveTheSameBytes() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(
                stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 2", "boatClass", classId.toString())),
                stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "boatClass", classId.toString()))));

        byte[] first = exporter.export(ORG, Set.of()).yaml();
        byte[] second = exporter.export(ORG, Set.of()).yaml();

        assertThat(first).isEqualTo(second);
        String text = new String(first, StandardCharsets.UTF_8);
        assertThat(text.indexOf("G 1")).isLessThan(text.indexOf("G 2"));
    }

    @Test
    void aReferenceToARecordWithoutANaturalKeyIsLeftOutAndNamed() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat", Map.of("sailNumber", "G 1", "lone", loneId.toString()))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat"));

        assertThat(exported.warnings()).singleElement().satisfies(warning -> assertThat(warning).contains("'lone'").contains("'note'"));
        assertThat(RecordsFile.parse(exported.yaml()).getFirst().payload()).containsOnlyKeys("sailNumber");
    }

    @Test
    void aSnapshotAttributeTheWriterDerivesIsNotExported() {
        when(scope.findAll(ORG, "boat")).thenReturn(List.of(stored(UUID.randomUUID(), "boat",
                Map.of("sailNumber", "G 1", "className", "470"))));
        when(definitions.snapshotsOf(ORG, "boat")).thenReturn(Map.of("className", new EntityDefinitionLookupPort.SnapshotView("boat-class", List.of("name"))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat"));

        assertThat(RecordsFile.parse(exported.yaml()).getFirst().payload()).containsOnlyKeys("sailNumber");
    }

    @Test
    void aSharedTypeExportsOnlyRecordsOwnedByTheRequestingOrganization() {
        when(scope.isShared(ORG, "boat-class")).thenReturn(true);
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(
                stored(UUID.randomUUID(), "boat-class", ORG, Map.of("name", "470")),
                stored(UUID.randomUUID(), "boat-class", "another-club", Map.of("name", "49er")),
                stored(UUID.randomUUID(), "boat-class", null, Map.of("name", "420"))));

        ExportRecordsUseCase.Exported exported = exporter.export(ORG, Set.of("boat-class"));

        assertThat(exported.counts()).containsExactly(Map.entry("boat-class", 1));
        assertThat(exported.warnings()).singleElement().satisfies(warning -> assertThat(warning).contains("held by a common"));
        assertThat(RecordsFile.parse(exported.yaml())).singleElement()
                .satisfies(record -> assertThat(record.payload()).containsEntry("name", "470"));
    }

    @Test
    void anUnknownTypeIsNotFound() {
        Set<String> unknown = Set.of("nonsense");
        assertThatThrownBy(() -> exporter.export(ORG, unknown)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void onlyAnAdministratorMayExport() {
        doThrow(new OrganizationAccessDeniedException(ORG)).when(guard).requireAdministration(ORG);

        assertThatThrownBy(() -> exporter.export(ORG, Set.of())).isInstanceOf(OrganizationAccessDeniedException.class);
    }

    private static EntityAttributeView attribute(String code, String linkedType) {
        return new EntityAttributeView(code, linkedType == null ? ValueKindView.TEXT : ValueKindView.REFERENCE, false, false, linkedType, false);
    }

    private static EntityObject stored(UUID id, String code, Map<String, Object> payload) {
        return stored(id, code, null, payload);
    }

    private static EntityObject stored(UUID id, String code, String ownerOrgKey, Map<String, Object> payload) {
        return EntityObject.builder().id(id).entityDefinitionCode(code).ownerOrgKey(ownerOrgKey).payload(payload).build();
    }
}
