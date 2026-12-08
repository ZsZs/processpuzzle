package com.processpuzzle.calendar.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every structural rule of a subscription, each with a case that breaks it. */
class EventSubscriptionRulesTest {

    private static final EntryTemplate GOOD = new EntryTemplate(EntryKindName.TIMED, param("title"),
            param("fromDate"), param("toDate"), null, null, false);

    @Test
    void anIdMustBeLowerCaseWords() {
        assertThat(upsert("Race Announced", GOOD).validate()).anyMatch(error -> error.contains("lower-case"));
        assertThat(upsert(null, GOOD).validate()).anyMatch(error -> error.contains("lower-case"));
    }

    @Test
    void aSubscriptionNeedsAnEventAndAnAction() {
        assertThat(new EventSubscription("race-announced", " ", Action.UPSERT, GOOD, null).validate())
                .anyMatch(error -> error.contains("needs an 'event'"));
        assertThat(new EventSubscription("race-announced", "RaceAnnounced", null, GOOD, null).validate())
                .anyMatch(error -> error.contains("needs an 'action'"));
    }

    @Test
    void aCancelNeedsATarget() {
        assertThat(new EventSubscription("race-canceled", "RaceCanceled", Action.CANCEL, null, null).validate())
                .anyMatch(error -> error.contains("needs a 'target'"));
    }

    @Test
    void anUpsertNeedsAnEntry() {
        assertThat(upsert("race-announced", null).validate()).anyMatch(error -> error.contains("needs an 'entry'"));
    }

    @Test
    void anUpsertNeedsBothTimes() {
        EntryTemplate noEnd = new EntryTemplate(EntryKindName.TIMED, param("title"), param("fromDate"), null, null,
                null, false);

        assertThat(upsert("race-announced", noEnd).validate()).anyMatch(error -> error.contains("'start' and 'end'"));
    }

    @Test
    void aFieldNamesEitherAParameterOrALiteralNotBoth() {
        EntryTemplate both = new EntryTemplate(EntryKindName.TIMED, new Mapping("title", "Race"), param("fromDate"),
                param("toDate"), null, null, false);
        EntryTemplate neither = new EntryTemplate(EntryKindName.TIMED, new Mapping(null, null), param("fromDate"),
                param("toDate"), null, null, false);

        assertThat(upsert("race-announced", both).validate()).anyMatch(error -> error.contains("not both or neither"));
        assertThat(upsert("race-announced", neither).validate())
                .anyMatch(error -> error.contains("not both or neither"));
    }

    @Test
    void anUpsertNamesNoTarget() {
        EventSubscription upsertWithTarget = new EventSubscription("race-announced", "RaceAnnounced", Action.UPSERT,
                GOOD, "race-canceled");

        assertThat(upsertWithTarget.validate()).anyMatch(error -> error.contains("only CANCEL takes"));
    }

    @Test
    void aLiteralIsAFieldValueToo() {
        EntryTemplate literal = new EntryTemplate(EntryKindName.TIMED, new Mapping(null, "Race"), param("fromDate"),
                param("toDate"), new Mapping(null, "race"), null, false);

        assertThat(upsert("race-announced", literal).validate()).isEmpty();
        assertThat(new Mapping(null, "x").isWellFormed()).isTrue();
        assertThat(new Mapping("p", null).isWellFormed()).isTrue();
        assertThat(new Mapping("p", "x").isWellFormed()).isFalse();
    }

    @Test
    void aCalendarRefusesBlankSubscriptionsAndMissingKindFields() {
        List<String> errors = new ArrayList<>();
        errors.addAll(calendar(Arrays.asList(null, upsert("race-announced", GOOD))).validate());
        assertThat(errors).anyMatch(error -> error.contains("must not be blank"));

        CalendarDefinition noKind = calendar(upsert("race-announced", GOOD));
        noKind.setKind(null);
        assertThat(noKind.validate()).anyMatch(error -> error.contains("are required"));
    }

    @Test
    void aCalendarWithoutSubscriptionsHasNothingToCheck() {
        assertThat(calendar().validate()).isEmpty();
    }

    private static CalendarDefinition calendar(EventSubscription... subscriptions) {
        return calendar(Arrays.asList(subscriptions));
    }

    private static CalendarDefinition calendar(List<EventSubscription> subscriptions) {
        return CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar").name("Club")
                .kind(CalendarKind.TEAM).eventSubscriptions(new ArrayList<>(subscriptions)).build();
    }

    private static EventSubscription upsert(String id, EntryTemplate entry) {
        return new EventSubscription(id, "RaceAnnounced", Action.UPSERT, entry, null);
    }

    private static Mapping param(String name) {
        return new Mapping(name, null);
    }
}
