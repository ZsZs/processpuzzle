package com.processpuzzle.calendar.definition.adapters.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.usecases.inbound.EventSubscriptionCheck;
import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort;
import com.processpuzzle.calendar.model.CalendarDefinitionInput;
import com.processpuzzle.calendar.model.CalendarEventAction;
import com.processpuzzle.calendar.model.CalendarEventEntryTemplate;
import com.processpuzzle.calendar.model.CalendarEventSubscription;
import com.processpuzzle.core.definition.Channel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;

/** The empty and absent cases of the mapper and the catalog check, which a seed file or an API client can produce. */
class CalendarSubscriptionGuardsTest {

    private final CalendarDefinitionMapper mapper = new CalendarDefinitionMapper();

    @Test
    void anAbsentOrBlankSubscriptionListMapsToNone() {
        assertThat(mapper.toDomain(new CalendarDefinitionInput().name("Club")).getEventSubscriptions()).isEmpty();

        CalendarDefinitionInput withBlank = new CalendarDefinitionInput().name("Club")
                .eventSubscriptions(Arrays.asList(null, new CalendarEventSubscription().id("race-canceled")
                        .event("RaceCanceled").action(CalendarEventAction.CANCEL).target("race-announced")));
        List<EventSubscription> domain = mapper.toDomain(withBlank).getEventSubscriptions();
        assertThat(domain).hasSize(2);
        assertThat(domain.get(0)).isNull();
    }

    @Test
    void aSubscriptionWithoutAnActionOrEntryMapsWithNothingInIt() {
        CalendarDefinitionInput input = new CalendarDefinitionInput().name("Club").eventSubscriptions(List.of(
                new CalendarEventSubscription().id("race-announced").event("RaceAnnounced")
                        .entry(new CalendarEventEntryTemplate())));

        EventSubscription domain = mapper.toDomain(input).getEventSubscriptions().get(0);

        assertThat(domain.action()).isNull();
        assertThat(domain.entry().kind()).isEqualTo(EventSubscription.EntryKindName.TIMED);
        assertThat(domain.entry().title()).isNull();
    }

    @Test
    void theModelOfADefinitionWithoutSubscriptionsIsEmptyAndANullSubscriptionStaysNull() {
        CalendarDefinition empty = CalendarDefinition.builder().orgKey("acme").definitionKey("club").name("Club")
                .kind(CalendarKind.TEAM).build();
        assertThat(mapper.toModel(empty).getEventSubscriptions()).isEmpty();

        CalendarDefinition withNull = CalendarDefinition.builder().orgKey("acme").definitionKey("club").name("Club")
                .kind(CalendarKind.TEAM).eventSubscriptions(new ArrayList<>(Arrays.asList(
                        (EventSubscription) null))).build();
        assertThat(mapper.toModel(withNull).getEventSubscriptions()).containsExactly((CalendarEventSubscription) null);
    }

    @Test
    void aSubscriptionOfAnUnknownEventIsCheckedAgainstTheCatalogOnlyForItsEvent() {
        CalendarEventCatalogPort catalog = (orgKey, eventId) -> Optional.of(
                new CalendarEventCatalogPort.CatalogEvent("sailrc-race", true, Map.of()));
        ObjectProvider<CalendarEventCatalogPort> provider = Mockito.mock(ObjectProvider.class);
        Mockito.when(provider.getIfUnique()).thenReturn(catalog);
        CalendarDefinition calendar = CalendarDefinition.builder().orgKey("acme").definitionKey("club").name("Club")
                .kind(CalendarKind.TEAM).eventSubscriptions(new ArrayList<>(Arrays.asList(
                        (EventSubscription) null,
                        new EventSubscription("race-canceled", "RaceCanceled", EventSubscription.Action.CANCEL, null,
                                "race-announced"),
                        new EventSubscription("no-event", null, EventSubscription.Action.UPSERT, null, null))))
                .channel(Channel.DRAFT).build();

        assertThat(new EventSubscriptionCheck(provider).violations("acme", calendar)).isEmpty();
    }
}
