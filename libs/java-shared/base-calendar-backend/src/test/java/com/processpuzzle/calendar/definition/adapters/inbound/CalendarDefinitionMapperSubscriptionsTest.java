package com.processpuzzle.calendar.definition.adapters.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.model.CalendarDefinitionInput;
import com.processpuzzle.calendar.model.CalendarEventAction;
import com.processpuzzle.calendar.model.CalendarEventEntryKind;
import com.processpuzzle.calendar.model.CalendarEventEntryTemplate;
import com.processpuzzle.calendar.model.CalendarEventFieldMapping;
import com.processpuzzle.calendar.model.CalendarEventSubscription;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CalendarDefinitionMapperSubscriptionsTest {

    private final CalendarDefinitionMapper mapper = new CalendarDefinitionMapper();

    @Test
    void theSubscriptionsOfAnInputReachTheDomain() {
        CalendarDefinitionInput input = new CalendarDefinitionInput().name("Club").eventSubscriptions(List.of(
                new CalendarEventSubscription().id("race-announced").event("RaceAnnounced")
                        .action(CalendarEventAction.UPSERT)
                        .entry(new CalendarEventEntryTemplate().kind(CalendarEventEntryKind.ALL_DAY)
                                .title(new CalendarEventFieldMapping().param("title"))
                                .start(new CalendarEventFieldMapping().param("fromDate"))
                                .end(new CalendarEventFieldMapping().param("toDate"))
                                .category(new CalendarEventFieldMapping().literal("race"))
                                .reference(true)),
                new CalendarEventSubscription().id("race-canceled").event("RaceCanceled")
                        .action(CalendarEventAction.CANCEL).target("race-announced")));

        List<EventSubscription> domain = mapper.toDomain(input).getEventSubscriptions();

        assertThat(domain).hasSize(2);
        EventSubscription announce = domain.get(0);
        assertThat(announce.action()).isEqualTo(EventSubscription.Action.UPSERT);
        assertThat(announce.entry().kind()).isEqualTo(EventSubscription.EntryKindName.ALL_DAY);
        assertThat(announce.entry().title().param()).isEqualTo("title");
        assertThat(announce.entry().category().literal()).isEqualTo("race");
        assertThat(announce.entry().location()).isNull();
        assertThat(announce.entry().reference()).isTrue();
        assertThat(domain.get(1).target()).isEqualTo("race-announced");
    }

    @Test
    void aMissingReferenceFlagReadsAsFalse() {
        CalendarDefinitionInput input = new CalendarDefinitionInput().name("Club").eventSubscriptions(List.of(
                new CalendarEventSubscription().id("race-announced").event("RaceAnnounced")
                        .action(CalendarEventAction.UPSERT)
                        .entry(new CalendarEventEntryTemplate()
                                .title(new CalendarEventFieldMapping().param("title"))
                                .start(new CalendarEventFieldMapping().param("fromDate"))
                                .end(new CalendarEventFieldMapping().param("toDate")))));

        EventSubscription announce = mapper.toDomain(input).getEventSubscriptions().get(0);

        assertThat(announce.entry().reference()).isFalse();
        assertThat(announce.entry().kind()).isEqualTo(EventSubscription.EntryKindName.TIMED);
    }

    @Test
    void theSubscriptionsOfTheDomainReachTheModel() {
        CalendarDefinition definition = CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar")
                .name("Club").eventSubscriptions(new ArrayList<>(List.of(
                        new EventSubscription("race-announced", "RaceAnnounced", EventSubscription.Action.UPSERT,
                                new EventSubscription.EntryTemplate(EventSubscription.EntryKindName.TIMED,
                                        new EventSubscription.Mapping("title", null),
                                        new EventSubscription.Mapping("fromDate", null),
                                        new EventSubscription.Mapping("toDate", null), null,
                                        new EventSubscription.Mapping("sailingPlace", null), true), null),
                        new EventSubscription("race-canceled", "RaceCanceled", EventSubscription.Action.CANCEL, null,
                                "race-announced")))).build();

        CalendarEventSubscription announce = mapper.toModel(definition).getEventSubscriptions().get(0);

        assertThat(announce.getAction()).isEqualTo(CalendarEventAction.UPSERT);
        assertThat(announce.getEntry().getKind()).isEqualTo(CalendarEventEntryKind.TIMED);
        assertThat(announce.getEntry().getTitle().getParam()).isEqualTo("title");
        assertThat(announce.getEntry().getLocation().getParam()).isEqualTo("sailingPlace");
        assertThat(announce.getEntry().getCategory()).isNull();
        assertThat(announce.getEntry().getReference()).isTrue();
        assertThat(mapper.toModel(definition).getEventSubscriptions().get(1).getTarget())
                .isEqualTo("race-announced");
    }
}
