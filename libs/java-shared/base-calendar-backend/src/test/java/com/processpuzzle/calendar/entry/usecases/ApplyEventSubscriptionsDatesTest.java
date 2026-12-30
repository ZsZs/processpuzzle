package com.processpuzzle.calendar.entry.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The all-day readings of {@link ApplyEventSubscriptions} and the subscriptions it has to skip over. */
class ApplyEventSubscriptionsDatesTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private final List<CalendarEntry> saved = new ArrayList<>();

    private ApplyEventSubscriptions applyWith(List<EventSubscription> subscriptions) {
        CalendarDefinitionRepository definitions = mock(CalendarDefinitionRepository.class);
        CalendarEntryRepository entries = mock(CalendarEntryRepository.class);
        OrganizationTimeZone zones = mock(OrganizationTimeZone.class);
        when(zones.of("acme")).thenReturn(ZoneId.of("Europe/Budapest"));
        CalendarDefinition calendar = CalendarDefinition.builder().orgKey("acme").definitionKey("club-calendar")
                .channel(Channel.RELEASED).kind(CalendarKind.TEAM).eventSubscriptions(subscriptions).build();
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc("acme", Channel.RELEASED))
                .thenReturn(List.of(calendar));
        when(entries.save(any(CalendarEntry.class))).thenAnswer(call -> {
            saved.add(call.getArgument(0));
            return call.getArgument(0);
        });
        when(entries.findByOrgKeyAndCalendarKeyAndSourceSubscriptionIdAndSourceSubjectId(anyString(), anyString(),
                anyString(), anyString())).thenReturn(Optional.empty());
        FindCalendarDefinition find = new FindCalendarDefinition(definitions, mock(OrganizationGuard.class),
                orgKey -> List.of());
        return new ApplyEventSubscriptions(find, entries, zones, mock(EntryPlatformFacts.class));
    }

    @Test
    void anAllDayPeriodReadsTheDateFromATimestamp() {
        ApplyEventSubscriptions apply = applyWith(List.of(allDay()));

        apply.apply(announced("2026-12-05T09:00:00Z", "2026-12-07T18:00:00Z"));

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getStartDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(saved.get(0).getEndDate()).isEqualTo(LocalDate.of(2026, 12, 7));
    }

    @Test
    void anAllDayPeriodWithAnUnreadableDateIsSkipped() {
        ApplyEventSubscriptions apply = applyWith(List.of(allDay()));

        apply.apply(announced("someday", "2026-12-07"));

        assertThat(saved).isEmpty();
    }

    @Test
    void anAllDayPeriodWithoutAnEndIsSkipped() {
        ApplyEventSubscriptions apply = applyWith(List.of(allDay()));

        apply.apply(new DefinedEventOccurred("acme", "RaceAnnounced", "sailrc-race", "race-1", Map.of(), T0, List.of(
                new OccurredParameter("title", EventParameterType.STRING, null, "Regatta"),
                new OccurredParameter("fromDate", EventParameterType.DATE, null, "2026-12-05"))));

        assertThat(saved).isEmpty();
    }

    @Test
    void aSubscriptionMissingFromTheListIsIgnoredNotFatal() {
        ApplyEventSubscriptions apply = applyWith(Arrays.asList(null, allDay()));

        apply.apply(announced("2026-12-05", "2026-12-06"));

        assertThat(saved).hasSize(1);
    }

    private static EventSubscription allDay() {
        return new EventSubscription("race-announced", "RaceAnnounced", Action.UPSERT,
                new EntryTemplate(EntryKindName.ALL_DAY, new Mapping("title", null), new Mapping("fromDate", null),
                        new Mapping("toDate", null), null, null, false), null);
    }

    private static DefinedEventOccurred announced(String from, String to) {
        return new DefinedEventOccurred("acme", "RaceAnnounced", "sailrc-race", "race-1", Map.of(), T0, List.of(
                new OccurredParameter("title", EventParameterType.STRING, null, "Regatta"),
                new OccurredParameter("fromDate", EventParameterType.STRING, null, from),
                new OccurredParameter("toDate", EventParameterType.STRING, null, to)));
    }
}
