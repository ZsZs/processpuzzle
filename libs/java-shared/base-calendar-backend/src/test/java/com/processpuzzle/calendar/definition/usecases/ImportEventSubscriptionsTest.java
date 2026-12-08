package com.processpuzzle.calendar.definition.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.usecases.inbound.ImportCalendarDefinitions;
import com.processpuzzle.calendar.definition.usecases.inbound.ImportOutcome;
import com.processpuzzle.core.definition.Channel;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The seed-file path: a YAML document with subscriptions must bind to the domain records it names. */
class ImportEventSubscriptionsTest {

    private static final String SEED = """
            calendar-definitions:
              - key: club-calendar
                name: Club calendar
                kind: TEAM
                visibility: PUBLIC
                publicDetail: FULL
                eventSubscriptions:
                  - id: race-announced
                    event: RaceAnnounced
                    action: UPSERT
                    entry:
                      kind: TIMED
                      title: { param: title }
                      start: { param: fromDate }
                      end: { param: toDate }
                      category: { literal: race }
                      reference: true
                  - id: race-canceled
                    event: RaceCanceled
                    action: CANCEL
                    target: race-announced
            """;

    @Test
    void theSubscriptionsOfASeedFileReachTheReleasedRow() throws Exception {
        CalendarDefinitionRepository repository = mock(CalendarDefinitionRepository.class);
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel(any(), any(), any())).thenReturn(Optional.empty());
        when(repository.save(any(CalendarDefinition.class))).thenAnswer(call -> call.getArgument(0));
        ImportCalendarDefinitions importer = new ImportCalendarDefinitions(repository,
                ImportCalendarDefinitionsTest.noCatalog());

        ImportOutcome outcome = importer.execute("acme", new ByteArrayInputStream(SEED.getBytes(StandardCharsets.UTF_8)),
                true);

        assertThat(outcome.errors()).isEmpty();
        ArgumentCaptor<CalendarDefinition> saved = ArgumentCaptor.forClass(CalendarDefinition.class);
        verify(repository, atLeastOnce()).save(saved.capture());
        List<CalendarDefinition> released = new ArrayList<>();
        saved.getAllValues().stream().filter(row -> row.getChannel() == Channel.RELEASED).forEach(released::add);
        assertThat(released).hasSize(1);
        List<EventSubscription> subscriptions = released.get(0).getEventSubscriptions();
        assertThat(subscriptions).hasSize(2);
        EventSubscription announce = subscriptions.get(0);
        assertThat(announce.action()).isEqualTo(EventSubscription.Action.UPSERT);
        assertThat(announce.entry().title().param()).isEqualTo("title");
        assertThat(announce.entry().category().literal()).isEqualTo("race");
        assertThat(announce.entry().reference()).isTrue();
        assertThat(subscriptions.get(1).target()).isEqualTo("race-announced");
    }
}
