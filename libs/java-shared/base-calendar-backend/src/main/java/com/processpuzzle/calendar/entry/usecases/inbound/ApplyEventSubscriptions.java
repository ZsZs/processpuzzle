package com.processpuzzle.calendar.entry.usecases.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.entry.domain.CalendarEntry;
import com.processpuzzle.calendar.entry.domain.CalendarEntryRepository;
import com.processpuzzle.calendar.entry.domain.EntryVisibility;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.shared.event.DefinedEventOccurred;
import com.processpuzzle.shared.event.OccurredParameter;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies a catalogued event to the released calendars that subscribe to it (docs/calendar/base-calendar-design-plan.md
 * §15). An UPSERT creates or updates the entry derived from the event's subject; a CANCEL marks the entry that the
 * target subscription derived as cancelled.
 *
 * <p>Idempotent: the derived entry is found by subscription and subject, so a redelivered occurrence changes nothing.
 * An occurrence older than the one last applied is ignored, so a late delivery cannot undo a newer change.
 *
 * <p>An occurrence whose mapped parameter carries no usable value is logged and skipped rather than refused: the
 * publication registry would redeliver a failing occurrence forever.
 */
@Service
@Transactional
public class ApplyEventSubscriptions {

    private static final Logger LOG = LoggerFactory.getLogger(ApplyEventSubscriptions.class);

    private final CalendarDefinitionRepository definitions;
    private final CalendarEntryRepository entries;
    private final OrganizationTimeZone zones;
    private final EntryPlatformFacts facts;

    public ApplyEventSubscriptions(CalendarDefinitionRepository definitions, CalendarEntryRepository entries,
                                   OrganizationTimeZone zones, EntryPlatformFacts facts) {
        this.definitions = definitions;
        this.entries = entries;
        this.zones = zones;
        this.facts = facts;
    }

    public void apply(DefinedEventOccurred occurred) {
        ZoneId zone = zones.of(occurred.orgKey());
        for (CalendarDefinition calendar : definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(occurred.orgKey(),
                Channel.RELEASED)) {
            if (calendar.getKind() != CalendarKind.TEAM) {
                continue;
            }
            for (EventSubscription subscription : calendar.getEventSubscriptions()) {
                if (subscription != null && occurred.eventDefinitionId().equals(subscription.event())) {
                    applyOne(calendar, subscription, occurred, zone);
                }
            }
        }
    }

    private void applyOne(CalendarDefinition calendar, EventSubscription subscription, DefinedEventOccurred occurred,
                          ZoneId zone) {
        if (subscription.action() == EventSubscription.Action.CANCEL) {
            cancel(calendar, subscription, occurred);
        } else {
            upsert(calendar, subscription, occurred, zone);
        }
    }

    private void upsert(CalendarDefinition calendar, EventSubscription subscription, DefinedEventOccurred occurred,
                        ZoneId zone) {
        Optional<CalendarEntry> existing = derivedEntry(calendar, subscription.id(), occurred);
        if (existing.isPresent() && isStale(existing.get(), occurred)) {
            return;
        }
        EventSubscription.EntryTemplate template = subscription.entry();
        String title = text(occurred, template.title());
        if (title == null) {
            LOG.warn("{}: subscription '{}' of calendar '{}' has no title for {}; skipped.", occurred.orgKey(),
                    subscription.id(), calendar.getDefinitionKey(), occurred.subjectId());
            return;
        }
        CalendarEntry entry = existing.orElseGet(() -> newDerivedEntry(calendar, subscription, occurred));
        if (!fillTimes(entry, template, occurred, zone)) {
            LOG.warn("{}: subscription '{}' of calendar '{}' has no usable times for {}; skipped.", occurred.orgKey(),
                    subscription.id(), calendar.getDefinitionKey(), occurred.subjectId());
            return;
        }
        boolean isNew = existing.isEmpty();
        entry.setTitle(title.strip());
        // Only a mapped field is the event's to write; an unmapped one stays as the organizer left it.
        if (template.category() != null) {
            entry.setCategory(text(occurred, template.category()));
        }
        if (template.location() != null) {
            entry.setLocation(text(occurred, template.location()));
        }
        entry.setCancelled(false);
        entry.setSourceOccurredAt(occurred.occurredAt());
        CalendarEntry saved = entries.save(entry);
        if (isNew) {
            facts.created(saved);
        } else {
            facts.updated(saved);
        }
    }

    private void cancel(CalendarDefinition calendar, EventSubscription subscription, DefinedEventOccurred occurred) {
        Optional<CalendarEntry> derived = derivedEntry(calendar, subscription.target(), occurred);
        if (derived.isEmpty() || isStale(derived.get(), occurred)) {
            return;
        }
        CalendarEntry entry = derived.get();
        entry.setCancelled(true);
        entry.setSourceOccurredAt(occurred.occurredAt());
        facts.updated(entries.save(entry));
    }

    private Optional<CalendarEntry> derivedEntry(CalendarDefinition calendar, String subscriptionId,
                                                 DefinedEventOccurred occurred) {
        return entries.findByOrgKeyAndCalendarKeyAndSourceSubscriptionIdAndSourceSubjectId(occurred.orgKey(),
                calendar.getDefinitionKey(), subscriptionId, occurred.subjectId());
    }

    private static boolean isStale(CalendarEntry entry, DefinedEventOccurred occurred) {
        return entry.getSourceOccurredAt() != null && occurred.occurredAt().isBefore(entry.getSourceOccurredAt());
    }

    private static CalendarEntry newDerivedEntry(CalendarDefinition calendar, EventSubscription subscription,
                                                 DefinedEventOccurred occurred) {
        return CalendarEntry.builder()
                .orgKey(occurred.orgKey())
                .calendarKey(calendar.getDefinitionKey())
                .kind(subscription.entry().kind() == EventSubscription.EntryKindName.ALL_DAY ? EntryKind.ALL_DAY
                        : EntryKind.TIMED)
                .visibility(EntryVisibility.PUBLIC)
                .organizerSub(CalendarEntry.SYSTEM_ORGANIZER)
                .sourceSubscriptionId(subscription.id())
                .sourceSubjectType(occurred.subjectType())
                .sourceSubjectId(occurred.subjectId())
                .build();
    }

    /**
     * Sets the entry's times from the template. Returns false, leaving the entry untouched, when a value is missing or
     * the period is empty.
     */
    private static boolean fillTimes(CalendarEntry entry, EventSubscription.EntryTemplate template,
                                     DefinedEventOccurred occurred, ZoneId zone) {
        if (template.kind() == EventSubscription.EntryKindName.ALL_DAY) {
            LocalDate start = date(occurred, template.start());
            LocalDate end = date(occurred, template.end());
            if (start == null || end == null) {
                return false;
            }
            // An exclusive end date: a single-day period still needs one day.
            entry.setKind(EntryKind.ALL_DAY);
            entry.setStartDate(start);
            entry.setEndDate(end.isAfter(start) ? end : start.plusDays(1));
            entry.setStartUtc(null);
            entry.setEndUtc(null);
            entry.setTimeZone(null);
            return true;
        }
        Instant start = instant(occurred, template.start(), zone);
        Instant end = instant(occurred, template.end(), zone);
        if (start == null || end == null || !end.isAfter(start)) {
            return false;
        }
        entry.setKind(EntryKind.TIMED);
        entry.setStartUtc(start);
        entry.setEndUtc(end);
        entry.setTimeZone(zone.getId());
        entry.setStartDate(null);
        entry.setEndDate(null);
        return true;
    }

    private static String text(DefinedEventOccurred occurred, EventSubscription.Mapping mapping) {
        Object value = value(occurred, mapping);
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        return String.valueOf(value);
    }

    private static Instant instant(DefinedEventOccurred occurred, EventSubscription.Mapping mapping, ZoneId zone) {
        Object value = value(occurred, mapping);
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(value));
        } catch (DateTimeException notAnInstant) {
            return parseLocalInstant(String.valueOf(value), zone);
        }
    }

    /** A timestamp without an offset, read in the organization's zone. Instant.parse already takes an offset. */
    private static Instant parseLocalInstant(String text, ZoneId zone) {
        try {
            return LocalDateTime.parse(text).atZone(zone).toInstant();
        } catch (DateTimeException notLocal) {
            return null;
        }
    }

    private static LocalDate date(DefinedEventOccurred occurred, EventSubscription.Mapping mapping) {
        Object value = value(occurred, mapping);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value);
        try {
            return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
        } catch (DateTimeException notADate) {
            return null;
        }
    }

    /** The value a mapping takes from the occurrence: a declared parameter's value, or the literal. */
    private static Object value(DefinedEventOccurred occurred, EventSubscription.Mapping mapping) {
        if (mapping == null) {
            return null;
        }
        if (!mapping.isParameter()) {
            return mapping.literal();
        }
        OccurredParameter parameter = occurred.parameter(mapping.param());
        return parameter == null ? null : parameter.value();
    }
}
