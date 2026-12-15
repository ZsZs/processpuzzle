package com.processpuzzle.event.adapter.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.ImportedItem;
import com.processpuzzle.core.definition.ParticipantResult;
import com.processpuzzle.event.domain.EventDefinition;
import com.processpuzzle.event.domain.EventDefinitionRepository;
import com.processpuzzle.event.usecase.DeleteEventDefinition;
import com.processpuzzle.event.usecase.ImportEventDefinitions;
import com.processpuzzle.event.usecase.ImportOutcome;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A starter's event file is written as drafts, all or nothing, and an install replaces the drafts it carried. */
class EventDefinitionImportParticipantTest {

    private static final String ORG = "org";
    private static final byte[] FILE = "event-definitions: []".getBytes();

    private final ImportEventDefinitions importer = mock(ImportEventDefinitions.class);
    private final EventDefinitionRepository repository = mock(EventDefinitionRepository.class);
    private final EventDefinitionImportParticipant participant = new EventDefinitionImportParticipant(importer, repository, new DeleteEventDefinition(repository));

    @Test
    void aWrittenFileReportsEachEventAsCreatedOrUpdated() throws IOException {
        EventDefinition existing = EventDefinition.builder().orgKey(ORG).id("race-announced").build();
        when(repository.findByOrgKeyAndChannelOrderByIdAsc(ORG, Channel.DRAFT)).thenReturn(List.of(existing));
        when(importer.execute(any(), any())).thenReturn(new ImportOutcome(1, 1, List.of(), List.of("race-announced", "race-canceled")));

        ParticipantResult result = participant.apply(ORG, "events/race.yaml", FILE);

        assertThat(result.errors()).isEmpty();
        assertThat(result.items()).containsExactly(
                new ImportedItem("race-announced", ImportedItem.Action.UPDATE),
                new ImportedItem("race-canceled", ImportedItem.Action.CREATE));
    }

    @Test
    void aRefusedFileWritesNothingAndNamesItsFile() throws IOException {
        when(importer.execute(any(), any())).thenReturn(ImportOutcome.rejected(List.of("'race-announced': unknown state")));

        ParticipantResult result = participant.apply(ORG, "events/race.yaml", FILE);

        assertThat(result.items()).isEmpty();
        assertThat(result.errors()).containsExactly("events/race.yaml: 'race-announced': unknown state");
    }

    @Test
    void removingAllDeletesTheDraftsAndNamesThem() {
        EventDefinition draft = EventDefinition.builder().orgKey(ORG).id("race-canceled").build();
        when(repository.findByOrgKeyAndChannelOrderByIdAsc(ORG, Channel.DRAFT)).thenReturn(List.of(draft));

        assertThat(participant.removeAll(ORG)).containsExactly("race-canceled");
        verify(repository).deleteByOrgKeyAndChannel(ORG, Channel.DRAFT);
    }

    @Test
    void anUpgradeWritesOnlyTheEventsItNamesAndKeepsTheOthers() throws IOException {
        byte[] file = """
                event-definitions:
                  - { id: RaceAnnounced, name: Announced, kind: MESSAGE }
                  - { id: RaceCanceled, name: Canceled, kind: MESSAGE }
                """.getBytes();
        when(importer.execute(any(), any())).thenReturn(new ImportOutcome(1, 0, List.of(), List.of("RaceCanceled")));

        assertThat(participant.supportsUpgrade()).isTrue();
        assertThat(participant.keysIn("events/race.yaml", file)).containsExactlyInAnyOrder("RaceAnnounced", "RaceCanceled");
        ParticipantResult result = participant.applyOnly(ORG, "events/race.yaml", file, Set.of("RaceCanceled"));

        assertThat(result.items()).containsExactly(new ImportedItem("RaceCanceled", ImportedItem.Action.CREATE));
        org.mockito.ArgumentCaptor<java.io.InputStream> written = org.mockito.ArgumentCaptor.forClass(java.io.InputStream.class);
        verify(importer).execute(org.mockito.ArgumentMatchers.eq(ORG), written.capture());
        assertThat(new String(written.getValue().readAllBytes())).contains("RaceCanceled").doesNotContain("RaceAnnounced");
    }

    @Test
    void anUpgradeRemovesDroppedDraftsAndReportsTheMissingOnesAsRefused() {
        EventDefinition draft = EventDefinition.builder().orgKey(ORG).id("RaceCanceled").build();
        when(repository.findByOrgKeyAndIdAndChannel(ORG, "RaceCanceled", Channel.DRAFT)).thenReturn(Optional.of(draft));
        when(repository.findByOrgKeyAndIdAndChannel(ORG, "Gone", Channel.DRAFT)).thenReturn(Optional.empty());

        var removal = participant.removeDrafts(ORG, Set.of("RaceCanceled", "Gone"));

        assertThat(removal.removed()).containsExactly("RaceCanceled");
        assertThat(removal.refused()).containsOnlyKeys("Gone");
        verify(repository).delete(draft);
    }
}
