package com.processpuzzle.calendar.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import java.util.List;
import org.junit.jupiter.api.Test;

class EventSubscriptionValidationTest {

    private static final EntryTemplate TIMED_ENTRY = new EntryTemplate(EntryKindName.TIMED, param("title"),
            param("fromDate"), param("toDate"), null, null, false);

    @Test
    void aWellFormedAnnounceAndCancelPairIsValid() {
        assertThat(calendar(upsert("race-announced", TIMED_ENTRY), cancel("race-canceled", "race-announced"))
                .validate()).isEmpty();
    }

    @Test
    void anUpsertNeedsATitleAndBothTimes() {
        EntryTemplate noTitle = new EntryTemplate(EntryKindName.TIMED, null, param("fromDate"), param("toDate"), null,
                null, false);

        assertThat(upsert("race-announced", noTitle).validate()).anyMatch(error -> error.contains("title"));
    }

    @Test
    void aCancelNeedsATargetThatIsAnUpsertOfTheSameCalendar() {
        CalendarDefinition calendar = calendar(upsert("race-announced", TIMED_ENTRY),
                cancel("race-canceled", "no-such-subscription"));

        assertThat(calendar.validate()).anyMatch(error -> error.contains("must target an UPSERT"));
    }

    @Test
    void aSubscriptionIdIsDeclaredOnce() {
        CalendarDefinition calendar = calendar(upsert("race-announced", TIMED_ENTRY),
                upsert("race-announced", TIMED_ENTRY));

        assertThat(calendar.validate()).anyMatch(error -> error.contains("declared twice"));
    }

    @Test
    void subscriptionsAreRefusedOnAResourceCalendar() {
        CalendarDefinition calendar = calendar(upsert("race-announced", TIMED_ENTRY));
        calendar.setKind(CalendarKind.RESOURCE);
        calendar.setCapacity(2);

        assertThat(calendar.validate()).anyMatch(error -> error.contains("only supported on a TEAM"));
    }

    private static CalendarDefinition calendar(EventSubscription... subscriptions) {
        return CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar").name("Club")
                .kind(CalendarKind.TEAM).eventSubscriptions(List.of(subscriptions)).build();
    }

    private static EventSubscription upsert(String id, EntryTemplate entry) {
        return new EventSubscription(id, "RaceAnnounced", Action.UPSERT, entry, null);
    }

    private static EventSubscription cancel(String id, String target) {
        return new EventSubscription(id, "RaceCanceled", Action.CANCEL, null, target);
    }

    private static Mapping param(String name) {
        return new Mapping(name, null);
    }
}
