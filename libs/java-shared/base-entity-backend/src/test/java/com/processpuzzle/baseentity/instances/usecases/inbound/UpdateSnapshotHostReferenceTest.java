package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.processpuzzle.baseentity.port.ManagedAttributesPort;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class UpdateSnapshotHostReferenceTest {

    private static final String ORG = "zszs";
    private static final UUID RACE_ID = UUID.fromString("20377102-3b5c-4a04-860d-3084c9eeafe7");
    private static final UUID DOCUMENT_ID = UUID.fromString("b7612768-9e43-4172-9520-64d266695cb0");

    @Test
    void updateSnapshotsAVisibleHostDocumentWhenTheReferenceChanges() {
        EntityObjectRepository repository = mock(EntityObjectRepository.class);
        EntityObjectScope scope = mock(EntityObjectScope.class);
        EntityDefinitionLookupPort lookup = mock(EntityDefinitionLookupPort.class);
        PayloadValidatorPort validator = mock(PayloadValidatorPort.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EntityDefinitionView raceDefinition = new EntityDefinitionView("sailrc-race", false,
            List.of(new EntityAttributeView("noticeOfRace", ValueKindView.REFERENCE, false, false, "Document", false)));
        EntityObject race = EntityObject.builder()
            .id(RACE_ID)
            .orgKey(ORG)
            .entityDefinitionCode("sailrc-race")
            .version(5L)
            .payload(Map.of("title", "Ansegeln"))
            .build();
        when(scope.find(ORG, "sailrc-race", RACE_ID)).thenReturn(Optional.of(race));
        when(scope.findSnapshotPayload(ORG, "Document", DOCUMENT_ID)).thenReturn(Optional.of(Map.of("title", "Notice of Race")));
        when(lookup.findByCode(ORG, "sailrc-race")).thenReturn(Optional.of(raceDefinition));
        when(lookup.snapshotsOf(ORG, "sailrc-race"))
            .thenReturn(Map.of("noticeOfRace", new SnapshotView("Document", List.of("title"))));
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        EntityObject updated = new UpdateEntityInstanceUseCase(repository, scope, lookup, validator, events, ManagedAttributesPort.NONE)
            .update(ORG, "sailrc-race", RACE_ID, 5L, Map.of("title", "Ansegeln", "noticeOfRace", DOCUMENT_ID.toString()));

        assertThat(updated.getPayload())
            .containsEntry("noticeOfRace", DOCUMENT_ID.toString())
            .containsEntry("noticeOfRace$snapshot", Map.of("title", "Notice of Race"));
        verify(scope).findSnapshotPayload(ORG, "Document", DOCUMENT_ID);
    }
}