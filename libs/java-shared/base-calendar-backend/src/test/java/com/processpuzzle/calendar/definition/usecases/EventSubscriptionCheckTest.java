package com.processpuzzle.calendar.definition.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import com.processpuzzle.calendar.definition.usecases.inbound.EventSubscriptionCheck;
import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort;
import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort.CatalogEvent;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.shared.event.EventParameterType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class EventSubscriptionCheckTest {

    private static final CatalogEvent RACE_ANNOUNCED = new CatalogEvent("sailrc-race", true, Map.of(
            "subject", EventParameterType.ENTITY_REF,
            "title", EventParameterType.STRING,
            "fromDate", EventParameterType.STRING,
            "toDate", EventParameterType.DATE,
            "count", EventParameterType.NUMBER));

    private static final CalendarEventCatalogPort CATALOG = (orgKey, eventId) -> "RaceAnnounced".equals(eventId)
            ? Optional.of(RACE_ANNOUNCED)
            : Optional.empty();

    @Test
    void aSubscriptionOnADeclaredEventPasses() {
        assertThat(check(CATALOG, upsert(timed("title", "fromDate", "toDate")))).isEmpty();
    }

    @Test
    void anEventTheCatalogDoesNotDefineIsReported() {
        assertThat(check(CATALOG, subscription("RaceCanceledX", Action.UPSERT, timed("title", "fromDate", "toDate"),
                null))).anyMatch(error -> error.contains("does not define"));
    }

    @Test
    void aMappedParameterTheEventDoesNotDeclareIsReported() {
        assertThat(check(CATALOG, upsert(timed("name", "fromDate", "toDate"))))
                .anyMatch(error -> error.contains("does not declare"));
    }

    @Test
    void aTimeMappedToANumberIsReported() {
        assertThat(check(CATALOG, upsert(timed("title", "count", "toDate"))))
                .anyMatch(error -> error.contains("must be STRING or DATE"));
    }

    @Test
    void aSubscriptionOnTheCalendarsOwnEntriesIsRefused() {
        CatalogEvent ownEntries = new CatalogEvent("calendar-entry", true, Map.of("title", EventParameterType.STRING));

        assertThat(check((orgKey, eventId) -> Optional.of(ownEntries), upsert(timed("title", "title", "title"))))
                .anyMatch(error -> error.contains("cannot react to itself"));
    }

    @Test
    void aCalendarWithoutACatalogAdapterIsNotChecked() {
        ObjectProvider<CalendarEventCatalogPort> none = mock(ObjectProvider.class);
        when(none.getIfUnique()).thenReturn(null);
        CalendarDefinition calendar = calendar(upsert(timed("unknown", "unknown", "unknown")));

        assertThat(new EventSubscriptionCheck(none).violations("acme", calendar)).isEmpty();
    }

    private static List<String> check(CalendarEventCatalogPort catalog, EventSubscription subscription) {
        ObjectProvider<CalendarEventCatalogPort> provider = mock(ObjectProvider.class);
        when(provider.getIfUnique()).thenReturn(catalog);
        return new EventSubscriptionCheck(provider).violations("acme", calendar(subscription));
    }

    private static CalendarDefinition calendar(EventSubscription... subscriptions) {
        return CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar").name("Club")
                .channel(Channel.DRAFT).kind(CalendarKind.TEAM).eventSubscriptions(List.of(subscriptions)).build();
    }

    private static EventSubscription upsert(EntryTemplate entry) {
        return subscription("RaceAnnounced", Action.UPSERT, entry, null);
    }

    private static EventSubscription subscription(String event, Action action, EntryTemplate entry, String target) {
        return new EventSubscription("race-announced", event, action, entry, target);
    }

    private static EntryTemplate timed(String title, String start, String end) {
        return new EntryTemplate(EntryKindName.TIMED, param(title), param(start), param(end), null, null, false);
    }

    private static Mapping param(String name) {
        return new Mapping(name, null);
    }
}
