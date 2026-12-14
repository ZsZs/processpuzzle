package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectRepository;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort.SnapshotView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.baseentity.instances.usecases.outbound.PayloadValidatorPort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** A rule of the created object reads the snapshot of the record its reference names, so the snapshot exists before validation. */
class CreateSnapshotOrderTest {

    private static final String ORG = "club-b";
    private static final UUID BOAT = UUID.fromString("55555555-5555-5555-5555-555555555555");

    @Test
    void theValidatorSeesTheSnapshotOfTheReferencedRecord() {
        EntityObjectRepository repository = mock(EntityObjectRepository.class);
        EntityObjectScope scope = mock(EntityObjectScope.class);
        EntityDefinitionLookupPort lookup = mock(EntityDefinitionLookupPort.class);
        PayloadValidatorPort validator = mock(PayloadValidatorPort.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EntityDefinitionView registration = new EntityDefinitionView("registration", false,
                List.of(new EntityAttributeView("boat", ValueKindView.REFERENCE, false, false, "boat", true)));
        EntityObject boat = mock(EntityObject.class);
        EntityObject saved = mock(EntityObject.class);
        Map<String, Object> boatPayload = Map.of("name", "Blue");
        when(boat.getPayload()).thenReturn(boatPayload);
        when(saved.getId()).thenReturn(UUID.randomUUID());
        when(lookup.findByCode(ORG, "registration")).thenReturn(Optional.of(registration));
        when(lookup.snapshotsOf(ORG, "registration")).thenReturn(Map.of("boat", new SnapshotView("boat", List.of("name"))));
        when(scope.requireWritable(ORG, "registration")).thenReturn(ORG);
        when(scope.findSnapshotPayload(ORG, "boat", BOAT)).thenReturn(Optional.of(boatPayload));
        when(repository.saveAndFlush(any())).thenReturn(saved);

        new CreateEntityInstanceUseCase(repository, scope, lookup, validator, events)
                .create(ORG, "registration", Map.of("boat", BOAT.toString()));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> validated = ArgumentCaptor.forClass(Map.class);
        verify(validator).validate(eq(ORG), eq(registration), validated.capture());
        assertThat(validated.getValue()).containsEntry("boat$snapshot", Map.of("name", "Blue"));
    }
}
