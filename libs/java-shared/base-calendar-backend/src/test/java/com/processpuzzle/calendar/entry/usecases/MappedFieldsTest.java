package com.processpuzzle.calendar.entry.usecases;

import static com.processpuzzle.calendar.entry.EntryFixtures.ALICE;
import static com.processpuzzle.calendar.entry.EntryFixtures.CALENDAR;
import static com.processpuzzle.calendar.entry.EntryFixtures.ORG;
import static com.processpuzzle.calendar.entry.EntryFixtures.calendar;
import static com.processpuzzle.calendar.entry.EntryFixtures.member;
import static com.processpuzzle.calendar.entry.EntryFixtures.timedEntry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarVisibility;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import com.processpuzzle.calendar.definition.domain.PublicDetail;
import com.processpuzzle.calendar.entry.EntryWiring;
import com.processpuzzle.calendar.entry.domain.BookingRequest;
import com.processpuzzle.calendar.entry.domain.CalendarEntry;
import com.processpuzzle.calendar.entry.domain.EntryView;
import com.processpuzzle.calendar.entry.domain.EntryVisibility;
import com.processpuzzle.calendar.entry.usecases.exception.MappedFieldReadOnlyException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A derived entry's fields that its event subscription maps are read-only; the others stay the organizer's (§15.3). */
class MappedFieldsTest {

    private static CalendarDefinition calendarWith(Mapping location) {
        CalendarDefinition definition = calendar(CalendarVisibility.AUTHENTICATED, PublicDetail.BUSY_ONLY);
        EntryTemplate template = new EntryTemplate(EntryKindName.TIMED, new Mapping("name", null),
                new Mapping("from", null), new Mapping("to", null), null, location, false);
        definition.setEventSubscriptions(new ArrayList<>(List.of(
                new EventSubscription("race-announced", "RaceAnnounced", Action.UPSERT, template, null))));
        return definition;
    }

    private static CalendarEntry derived() {
        CalendarEntry entry = timedEntry(ALICE, EntryVisibility.PUBLIC);
        entry.setSourceSubscriptionId("race-announced");
        entry.setSourceSubjectType("race");
        entry.setSourceSubjectId("race-1");
        return entry;
    }

    /** The stored entry's own values, with the given title, location and times. */
    private static BookingRequest request(String title, String location, String start, String end, Long version) {
        return new BookingRequest(EntryKind.TIMED, title, null, location, "meeting", EntryVisibility.PUBLIC,
                Instant.parse(start), Instant.parse(end), "UTC", null, null, version);
    }

    private static EntryWiring wired(CalendarEntry stored, CalendarDefinition definition) {
        EntryWiring wiring = new EntryWiring(member(ALICE), definition);
        when(wiring.repository.findByIdAndOrgKeyAndCalendarKey(stored.getId(), ORG, CALENDAR)).thenReturn(Optional.of(stored));
        return wiring;
    }

    @Test
    void aMappedTitleCannotBeChangedByHand() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(null));

        assertThatThrownBy(() -> wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Renamed", "Room 1", "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null)))
                .isInstanceOf(MappedFieldReadOnlyException.class)
                .satisfies(e -> assertThat(((MappedFieldReadOnlyException) e).getFields()).containsExactly("title"));
        assertThat(stored.getTitle()).isEqualTo("Planning");
    }

    @Test
    void mappedTimesCannotBeMovedByHand() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(null));

        assertThatThrownBy(() -> wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Planning", "Room 1", "2026-12-01T11:00:00Z", "2026-12-01T12:00:00Z", null)))
                .isInstanceOf(MappedFieldReadOnlyException.class);
    }

    @Test
    void anUnmappedLocationStaysEditable() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(null));

        EntryView updated = wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Planning", "Room 9", "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null));

        assertThat(updated.entry().getLocation()).isEqualTo("Room 9");
    }

    @Test
    void aMappedLocationIsReadOnly() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(new Mapping("venue", null)));

        assertThatThrownBy(() -> wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Planning", "Room 9", "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null)))
                .isInstanceOf(MappedFieldReadOnlyException.class)
                .satisfies(e -> assertThat(((MappedFieldReadOnlyException) e).getFields()).containsExactly("location"));
    }

    @Test
    void resendingTheSourceValuesIsAllowed() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(new Mapping("venue", null)));

        EntryView updated = wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Planning", "Room 1", "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null));

        assertThat(updated.entry().getTitle()).isEqualTo("Planning");
    }

    @Test
    void theReadOnlyFieldsAreTheOnesTheEventSets() {
        CalendarEntry stored = derived();
        EntryWiring wiring = wired(stored, calendarWith(new Mapping("venue", null)));

        EntryView view = wiring.get().get(ORG, CALENDAR, stored.getId());

        assertThat(view.mappedFields()).containsExactly("title", "time", "location");
    }

    @Test
    void aHandWrittenEntryHasNoReadOnlyFields() {
        CalendarEntry stored = timedEntry(ALICE, EntryVisibility.PUBLIC);
        EntryWiring wiring = wired(stored, calendarWith(new Mapping("venue", null)));

        assertThat(wiring.get().get(ORG, CALENDAR, stored.getId()).mappedFields()).isEmpty();
    }

    @Test
    void aHandWrittenEntryIsNeverRefused() {
        CalendarEntry stored = timedEntry(ALICE, EntryVisibility.PUBLIC);
        EntryWiring wiring = wired(stored, calendarWith(new Mapping("venue", null)));

        EntryView updated = wiring.update().update(ORG, CALENDAR, stored.getId(),
                request("Renamed", "Room 9", "2026-12-01T11:00:00Z", "2026-12-01T12:00:00Z", null));

        assertThat(updated.entry().getTitle()).isEqualTo("Renamed");
    }
}
