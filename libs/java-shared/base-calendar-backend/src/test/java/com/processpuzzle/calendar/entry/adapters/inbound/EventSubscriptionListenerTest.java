package com.processpuzzle.calendar.entry.adapters.inbound;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.processpuzzle.calendar.entry.usecases.inbound.ApplyEventSubscriptions;
import com.processpuzzle.shared.event.DefinedEventOccurred;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventSubscriptionListenerTest {

    @Test
    void anOccurrenceIsHandedToTheUseCase() {
        ApplyEventSubscriptions apply = mock(ApplyEventSubscriptions.class);
        DefinedEventOccurred occurred = new DefinedEventOccurred("acme", "RaceAnnounced", "sailrc-race", "race-1",
                Map.of(), Instant.parse("2026-12-01T10:00:00Z"), List.of());

        new EventSubscriptionListener(apply).on(occurred);

        verify(apply).apply(occurred);
    }
}
