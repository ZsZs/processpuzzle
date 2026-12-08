package com.processpuzzle.calendar.entry.usecases.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.entry.domain.CalendarEntry;
import com.processpuzzle.calendar.entry.usecases.exception.MappedFieldReadOnlyException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The read-only rule of a derived entry (§15.3): its title and times are always set by the event, and its location and
 * category while the subscription maps them. The fields it does not map stay the organizer's to change.
 */
final class MappedFields {

    private MappedFields() {
    }

    /**
     * @param definition the calendar, whose subscriptions say which fields the event sets
     * @param entry the stored entry, as it is now
     * @param replacement the entry the request would store
     * @throws MappedFieldReadOnlyException when the request changes a field the event sets; a hand-written entry is never refused
     */
    static void refuseChanges(CalendarDefinition definition, CalendarEntry entry, CalendarEntry replacement) {
        if (!entry.isDerived()) {
            return;
        }
        EventSubscription.EntryTemplate template = definition.getEventSubscriptions().stream()
                .filter(subscription -> subscription != null && subscription.id().equals(entry.getSourceSubscriptionId()))
                .map(EventSubscription::entry)
                .findFirst()
                .orElse(null);
        List<String> changed = new ArrayList<>();
        if (!Objects.equals(normal(entry.getTitle()), normal(replacement.getTitle()))) {
            changed.add("title");
        }
        if (entry.timeDiffersFrom(replacement)) {
            changed.add("start and end");
        }
        if (template != null && template.location() != null
                && !Objects.equals(normal(entry.getLocation()), normal(replacement.getLocation()))) {
            changed.add("location");
        }
        if (template != null && template.category() != null
                && !Objects.equals(normal(entry.getCategory()), normal(replacement.getCategory()))) {
            changed.add("category");
        }
        if (!changed.isEmpty()) {
            throw new MappedFieldReadOnlyException(changed);
        }
    }

    private static String normal(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
