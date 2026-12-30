package com.processpuzzle.calendar.entry.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import com.processpuzzle.calendar.definition.usecases.inbound.FindCalendarDefinition;
import com.processpuzzle.calendar.entry.domain.CalendarEntry;
import com.processpuzzle.calendar.entry.domain.CalendarEntryRepository;
import com.processpuzzle.calendar.entry.usecases.inbound.ApplyEventSubscriptions;
import com.processpuzzle.calendar.entry.usecases.inbound.EntryPlatformFacts;
import com.processpuzzle.calendar.entry.usecases.inbound.OrganizationTimeZone;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.shared.event.DefinedEventOccurred;
import com.processpuzzle.shared.event.EventParameterType;
import com.processpuzzle.shared.event.OccurredParameter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The branches of {@link ApplyEventSubscriptions} that read dates and times, and the cancel paths. */
class ApplyEventSubscriptionsPeriodsTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final List<CalendarEntry> store = new ArrayList<>();
    private final EntryPlatformFacts facts = mock(EntryPlatformFacts.class);

    private ApplyEventSubscriptions applyWith(EventSubscription... subscriptions) {
        CalendarDefinitionRepository definitions = mock(CalendarDefinitionRepository.class);
        CalendarEntryRepository entries = mock(CalendarEntryRepository.class);
        OrganizationTimeZone zones = mock(OrganizationTimeZone.class);
        when(zones.of("acme")).thenReturn(ZoneId.of("Europe/Budapest"));
        CalendarDefinition calendar = CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar")
                .channel(Channel.RELEASED).kind(CalendarKind.TEAM).eventSubscriptions(List.of(subscriptions)).build();
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc("acme", Channel.RELEASED))
                .thenReturn(List.of(calendar));
        when(entries.save(any(CalendarEntry.class))).thenAnswer(call -> {
            CalendarEntry entry = call.getArgument(0);
            if (entry.getId() == null) {
                entry.setId(UUID.randomUUID());
            }
            if (store.stream().noneMatch(stored -> stored == entry)) {
                store.add(entry);
            }
            return entry;
        });
        when(entries.findByOrgKeyAndCalendarKeyAndSourceSubscriptionIdAndSourceSubjectId(anyString(), anyString(),
                anyString(), anyString())).thenAnswer(call -> store.stream()
                .filter(entry -> call.getArgument(2).equals(entry.getSourceSubscriptionId())
                        && call.getArgument(3).equals(entry.getSourceSubjectId()))
                .findFirst());
        FindCalendarDefinition find = new FindCalendarDefinition(definitions, mock(OrganizationGuard.class),
                orgKey -> List.of());
        return new ApplyEventSubscriptions(find, entries, zones, facts);
    }

    @Test
    void anAllDayPeriodBecomesAnAllDayEntryWithAnExclusiveEnd() {
        ApplyEventSubscriptions apply = applyWith(allDay());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.DATE, "2026-12-05"),
                param("toDate", EventParameterType.DATE, "2026-12-07"))));

        CalendarEntry entry = store.get(0);
        assertThat(entry.getKind()).isEqualTo(EntryKind.ALL_DAY);
        assertThat(entry.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(entry.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(entry.getStartUtc()).isNull();
    }

    @Test
    void aOneDayPeriodStillOccupiesOneDay() {
        ApplyEventSubscriptions apply = applyWith(allDay());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.DATE, "2026-12-05"),
                param("toDate", EventParameterType.DATE, "2026-12-05"))));

        assertThat(store.get(0).getEndDate()).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void aTimestampWithAnOffsetIsReadAsThatInstant() {
        ApplyEventSubscriptions apply = applyWith(timed());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.STRING, "2026-12-05T09:00:00+01:00"),
                param("toDate", EventParameterType.STRING, "2026-12-05T11:00:00+01:00"))));

        assertThat(store.get(0).getStartUtc()).isEqualTo(Instant.parse("2026-12-05T08:00:00Z"));
    }

    @Test
    void aTimestampWithoutAnOffsetIsReadInTheOrganizationsZone() {
        ApplyEventSubscriptions apply = applyWith(timed());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.STRING, "2026-12-05T09:00:00"),
                param("toDate", EventParameterType.STRING, "2026-12-05T11:00:00"))));

        assertThat(store.get(0).getStartUtc()).isEqualTo(Instant.parse("2026-12-05T08:00:00Z"));
        assertThat(store.get(0).getTimeZone()).isEqualTo("Europe/Budapest");
    }

    @Test
    void aPeriodThatEndsBeforeItStartsIsSkipped() {
        ApplyEventSubscriptions apply = applyWith(timed());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.STRING, "2026-12-05T11:00:00Z"),
                param("toDate", EventParameterType.STRING, "2026-12-05T09:00:00Z"))));

        assertThat(store).isEmpty();
    }

    @Test
    void aTimeThatIsNotATimeIsSkipped() {
        ApplyEventSubscriptions apply = applyWith(timed());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("fromDate", EventParameterType.STRING, "next tuesday"),
                param("toDate", EventParameterType.STRING, "2026-12-05T11:00:00Z"))));

        assertThat(store).isEmpty();
    }

    @Test
    void aMissingTimeIsSkipped() {
        ApplyEventSubscriptions apply = applyWith(timed());

        apply.apply(occurrence("race-1", "Regatta", T0, List.of(
                param("toDate", EventParameterType.STRING, "2026-12-05T11:00:00Z"))));

        assertThat(store).isEmpty();
    }

    @Test
    void aStaleCancelDoesNotHideANewerAnnouncement() {
        ApplyEventSubscriptions apply = applyWith(timed(), cancel());
        apply.apply(occurrence("race-1", "Regatta", T0.plusSeconds(120), timedParams()));

        apply.apply(new DefinedEventOccurred("acme", "RaceCanceled", "sailrc-race", "race-1", Map.of(), T0, List.of()));

        assertThat(store.get(0).isCancelled()).isFalse();
    }

    @Test
    void aSavedEntryIsPublishedAsCreatedThenUpdated() {
        ApplyEventSubscriptions apply = applyWith(timed());
        apply.apply(occurrence("race-1", "Regatta", T0, timedParams()));
        apply.apply(occurrence("race-1", "Regatta renamed", T0.plusSeconds(60), timedParams()));

        verify(facts).created(store.get(0));
        verify(facts).updated(store.get(0));
        assertThat(store.get(0).getTitle()).isEqualTo("Regatta renamed");
    }

    private static EventSubscription allDay() {
        return new EventSubscription("race-announced", "RaceAnnounced", Action.UPSERT,
                new EntryTemplate(EntryKindName.ALL_DAY, param("title"), param("fromDate"), param("toDate"), null,
                        null, false), null);
    }

    private static EventSubscription timed() {
        return new EventSubscription("race-announced", "RaceAnnounced", Action.UPSERT,
                new EntryTemplate(EntryKindName.TIMED, param("title"), param("fromDate"), param("toDate"), null, null,
                        false), null);
    }

    private static EventSubscription cancel() {
        return new EventSubscription("race-canceled", "RaceCanceled", Action.CANCEL, null, "race-announced");
    }

    private static List<OccurredParameter> timedParams() {
        return List.of(param("fromDate", EventParameterType.STRING, "2026-12-05T09:00:00Z"),
                param("toDate", EventParameterType.STRING, "2026-12-05T11:00:00Z"));
    }

    private static DefinedEventOccurred occurrence(String raceId, String title, Instant at,
                                                   List<OccurredParameter> periods) {
        List<OccurredParameter> parameters = new ArrayList<>(periods);
        parameters.add(0, new OccurredParameter("title", EventParameterType.STRING, null, title));
        return new DefinedEventOccurred("acme", "RaceAnnounced", "sailrc-race", raceId, Map.of(), at, parameters);
    }

    private static OccurredParameter param(String name, EventParameterType type, String value) {
        return new OccurredParameter(name, type, null, value);
    }

    private static Mapping param(String name) {
        return new Mapping(name, null);
    }
}
