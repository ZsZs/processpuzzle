package com.processpuzzle.calendar.entry.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Action;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryKindName;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import com.processpuzzle.calendar.definition.usecases.inbound.FindCalendarDefinition;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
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
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ApplyEventSubscriptionsTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ANNOUNCED = "RaceAnnounced";
    private static final String CANCELED = "RaceCanceled";

    private final List<CalendarEntry> store = new ArrayList<>();
    private final EntryPlatformFacts facts = mock(EntryPlatformFacts.class);
    private CalendarDefinitionRepository definitions;
    private InstalledCalendarStarterLookupPort installedStarters;
    private OrganizationTimeZone zones;
    private ApplyEventSubscriptions apply;

    @BeforeEach
    void setUp() {
        definitions = mock(CalendarDefinitionRepository.class);
        CalendarEntryRepository entries = mock(CalendarEntryRepository.class);
        zones = mock(OrganizationTimeZone.class);
        installedStarters = mock(InstalledCalendarStarterLookupPort.class);
        when(zones.of("acme")).thenReturn(ZoneId.of("Europe/Budapest"));
        when(installedStarters.installedStarterIds("acme")).thenReturn(List.of("sail-race-control"));
        when(definitions.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control"))
                .thenReturn(List.of(clubCalendar()));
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
                .filter(entry -> call.getArgument(0).equals(entry.getOrgKey())
                        && call.getArgument(1).equals(entry.getCalendarKey())
                        && call.getArgument(2).equals(entry.getSourceSubscriptionId())
                        && call.getArgument(3).equals(entry.getSourceSubjectId()))
                .findFirst());
        FindCalendarDefinition find = new FindCalendarDefinition(definitions, mock(OrganizationGuard.class), installedStarters);
        apply = new ApplyEventSubscriptions(find, entries, zones, facts);
    }

    @Test
    void anAnnouncedRaceBecomesADerivedEntry() {
        apply.apply(announced("race-1", "Spring Cup", T0));

        assertThat(store).hasSize(1);
        CalendarEntry entry = store.get(0);
        assertThat(entry.getTitle()).isEqualTo("Spring Cup");
        assertThat(entry.getStartUtc()).isEqualTo(T0);
        assertThat(entry.getEndUtc()).isEqualTo(T0.plusSeconds(7200));
        assertThat(entry.getSourceSubjectId()).isEqualTo("race-1");
        assertThat(entry.getOrganizerSub()).isEqualTo(CalendarEntry.SYSTEM_ORGANIZER);
        assertThat(entry.isCancelled()).isFalse();
        verify(facts).created(entry);
    }

    @Test
    void aRedeliveredOccurrenceUpdatesTheSameEntry() {
        apply.apply(announced("race-1", "Spring Cup", T0));
        apply.apply(announced("race-1", "Spring Cup", T0));

        assertThat(store).hasSize(1);
    }

    @Test
    void aStaleOccurrenceDoesNotUndoANewerChange() {
        apply.apply(announced("race-1", "Renamed", T0.plusSeconds(3600)));
        apply.apply(announced("race-1", "Original", T0));

        assertThat(store.get(0).getTitle()).isEqualTo("Renamed");
    }

    @Test
    void aCancelMarksTheDerivedEntryAndAReAnnounceReinstatesIt() {
        apply.apply(announced("race-1", "Spring Cup", T0));
        apply.apply(canceled("race-1", T0.plusSeconds(60)));
        assertThat(store.get(0).isCancelled()).isTrue();

        apply.apply(announced("race-1", "Spring Cup", T0.plusSeconds(120)));
        assertThat(store.get(0).isCancelled()).isFalse();
        assertThat(store).hasSize(1);
    }

    @Test
    void aCancelForARaceWithoutAnEntryDoesNothing() {
        apply.apply(canceled("race-9", T0));

        assertThat(store).isEmpty();
    }

    @Test
    void anOccurrenceWithoutAUsableTitleIsSkipped() {
        apply.apply(new DefinedEventOccurred("acme", ANNOUNCED, "sailrc-race", "race-2", java.util.Map.of(), T0,
                List.of(new OccurredParameter("fromDate", EventParameterType.STRING, null, "2026-12-01T10:00:00Z"),
                        new OccurredParameter("toDate", EventParameterType.STRING, null, "2026-12-01T12:00:00Z"))));

        assertThat(store).isEmpty();
    }

    @Test
    void aRaceOfAnotherEventIsIgnored() {
        apply.apply(new DefinedEventOccurred("acme", "SomethingElse", "sailrc-race", "race-3", java.util.Map.of(), T0,
                List.of()));

        assertThat(store).isEmpty();
    }

    @Test
    void anInstalledStarterSharesItsDefinitionButKeepsEntriesOrganizationScoped() {
        when(installedStarters.installedStarterIds("org-b")).thenReturn(List.of("sail-race-control"));
        when(zones.of("org-b")).thenReturn(ZoneId.of("Europe/Budapest"));

        apply.apply(announced("race-1", "Spring Cup", T0));
        apply.apply(announced("org-b", "race-1", "Spring Cup", T0));

        assertThat(store).extracting(CalendarEntry::getOrgKey).containsExactly("acme", "org-b");
        assertThat(store).extracting(CalendarEntry::getCalendarKey).containsOnly("public-events");
    }

    @Test
    void anOrganizationWithoutTheStarterDoesNotApplyItsCalendarSubscription() {
        when(zones.of("org-without-starter")).thenReturn(ZoneId.of("Europe/Budapest"));

        apply.apply(announced("org-without-starter", "race-1", "Spring Cup", T0));

        assertThat(store).isEmpty();
    }

    private static DefinedEventOccurred announced(String raceId, String title, Instant at) {
        return announced("acme", raceId, title, at);
    }

    private static DefinedEventOccurred announced(String orgKey, String raceId, String title, Instant at) {
        return new DefinedEventOccurred(orgKey, ANNOUNCED, "sailrc-race", raceId, java.util.Map.of(), at, List.of(
                new OccurredParameter("title", EventParameterType.STRING, null, title),
                new OccurredParameter("fromDate", EventParameterType.STRING, null, "2026-12-01T10:00:00Z"),
                new OccurredParameter("toDate", EventParameterType.STRING, null, "2026-12-01T12:00:00Z")));
    }

    private static DefinedEventOccurred canceled(String raceId, Instant at) {
        return new DefinedEventOccurred("acme", CANCELED, "sailrc-race", raceId, java.util.Map.of(), at, List.of());
    }

    private static CalendarDefinition clubCalendar() {
        EventSubscription announce = new EventSubscription("race-announced", ANNOUNCED, Action.UPSERT,
                new EntryTemplate(EntryKindName.TIMED, param("title"), param("fromDate"), param("toDate"),
                        new Mapping(null, "race"), param("sailingPlace"), true), null);
        EventSubscription cancel = new EventSubscription("race-canceled", CANCELED, Action.CANCEL, null,
                "race-announced");
        CalendarDefinition calendar = CalendarDefinition.starterOwned(
                "sail-race-control", "public-events", Channel.RELEASED);
        calendar.setKind(CalendarKind.TEAM);
        calendar.setEventSubscriptions(List.of(announce, cancel));
        return calendar;
    }

    private static Mapping param(String name) {
        return new Mapping(name, null);
    }
}
