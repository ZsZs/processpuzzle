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
import com.processpuzzle.event.usecase.ImportEventDefinitions;
import com.processpuzzle.event.usecase.ImportOutcome;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A starter's event file is written as drafts, all or nothing, and an install replaces the drafts it carried. */
class EventDefinitionImportParticipantTest {

    private static final String ORG = "org";
    private static final byte[] FILE = "event-definitions: []".getBytes();

    private final ImportEventDefinitions importer = mock(ImportEventDefinitions.class);
    private final EventDefinitionRepository repository = mock(EventDefinitionRepository.class);
    private final EventDefinitionImportParticipant participant = new EventDefinitionImportParticipant(importer, repository);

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
}
