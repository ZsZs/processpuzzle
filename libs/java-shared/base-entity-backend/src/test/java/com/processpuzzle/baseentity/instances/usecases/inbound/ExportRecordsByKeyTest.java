package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.adapter.inbound.RecordsFile;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.core.definition.RecordExportPort.RecordExport;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The records a starter tracks, exported by their keys: each key finds its record, and a key whose record is gone is missing. */
class ExportRecordsByKeyTest {

    private static final String ORG = "acme";
    private static final String BOAT_CLASS_NAME = "boat-class\u0001name\u0001470";

    private final OrganizationGuard guard = mock(OrganizationGuard.class);
    private final EntityObjectScope scope = mock(EntityObjectScope.class);
    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final ExportRecordsUseCase exporter = new ExportRecordsUseCase(guard, scope, definitions);

    @BeforeEach
    void setUp() {
        EntityDefinitionView boatClass = new EntityDefinitionView("boat-class", false,
                List.of(new EntityAttributeView("name", EntityAttributeView.ValueKindView.TEXT, false, false, null, false)),
                null, "boat-class", List.of(List.of("name")));
        when(definitions.findByCode(ORG, "boat-class")).thenReturn(Optional.of(boatClass));
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(
                EntityObject.builder().id(UUID.randomUUID()).entityDefinitionCode("boat-class").payload(Map.of("name", "470", "crew", 2)).build(),
                EntityObject.builder().id(UUID.randomUUID()).entityDefinitionCode("boat-class").payload(Map.of("name", "49er")).build()));
    }

    @Test
    void aKeyExportsItsRecordAsItIsStoredNow() {
        RecordExport export = exporter.exportRecords(ORG, Set.of(BOAT_CLASS_NAME));

        assertThat(export.missing()).isEmpty();
        assertThat(RecordsFile.parse(export.yaml())).singleElement().satisfies(record -> {
            assertThat(record.code()).isEqualTo("boat-class");
            assertThat(record.payload()).containsEntry("name", "470").containsEntry("crew", 2);
        });
    }

    @Test
    void theFileIsSortedByKeyWhateverOrderTheKeysCameIn() {
        RecordExport export = exporter.exportRecords(ORG, Set.of("boat-class\u0001name\u000149er", BOAT_CLASS_NAME));

        assertThat(RecordsFile.parse(export.yaml())).extracting(record -> record.payload().get("name")).containsExactly("470", "49er");
    }

    @Test
    void aKeyWhoseRecordIsGoneOrWhoseTypeIsGoneIsMissing() {
        RecordExport export = exporter.exportRecords(ORG, Set.of("boat-class\u0001name\u0001999", "nonsense\u0001name\u0001x",
                "no-separators"));

        assertThat(export.missing()).containsExactlyInAnyOrder("boat-class\u0001name\u0001999", "nonsense\u0001name\u0001x", "no-separators");
        assertThat(RecordsFile.parse(export.yaml())).isEmpty();
    }

    @Test
    void aKeyExportsOnlyRecordsOwnedByTheRequestingOrganizationForASharedType() {
        when(scope.isShared(ORG, "boat-class")).thenReturn(true);
        when(scope.findAll(ORG, "boat-class")).thenReturn(List.of(
                sharedRecord(ORG, "470"), sharedRecord("another-club", "49er"), sharedRecord(null, "420")));

        RecordExport export = exporter.exportRecords(ORG,
                Set.of(BOAT_CLASS_NAME, "boat-class\u0001name\u000149er", "boat-class\u0001name\u0001420"));

        assertThat(export.missing()).containsExactlyInAnyOrder("boat-class\u0001name\u000149er", "boat-class\u0001name\u0001420");
        assertThat(RecordsFile.parse(export.yaml())).singleElement()
                .satisfies(record -> assertThat(record.payload()).containsEntry("name", "470"));
    }

    @Test
    void theKeyOfAStoredRecordIsTheKeyTheRecordIsFoundBy() {
        assertThat(RecordPlanner.keyOf("boat-class", List.of("name"), Map.of("name", "470"))).contains(BOAT_CLASS_NAME);
    }

    private static EntityObject sharedRecord(String ownerOrgKey, String name) {
        return EntityObject.builder().id(UUID.randomUUID()).orgKey("sailing-common").ownerOrgKey(ownerOrgKey)
                .entityDefinitionCode("boat-class").payload(Map.of("name", name)).build();
    }
}
