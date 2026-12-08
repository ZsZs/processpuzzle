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

    static final String TITLE = "title";
    static final String TIME = "time";
    static final String LOCATION = "location";
    static final String CATEGORY = "category";

    private MappedFields() {
    }

    /** The fields of {@code entry} that a person may not change by hand; empty for an entry booked by hand. */
    static List<String> readOnly(CalendarDefinition definition, CalendarEntry entry) {
        if (!entry.isDerived()) {
            return List.of();
        }
        EventSubscription.EntryTemplate template = template(definition, entry);
        List<String> fields = new ArrayList<>(List.of(TITLE, TIME));
        if (template != null && template.location() != null) {
            fields.add(LOCATION);
        }
        if (template != null && template.category() != null) {
            fields.add(CATEGORY);
        }
        return fields;
    }

    /**
     * @param definition the calendar, whose subscriptions say which fields the event sets
     * @param entry the stored entry, as it is now
     * @param replacement the entry the request would store
     * @throws MappedFieldReadOnlyException naming the read-only fields the request would change
     */
    static void refuseChanges(CalendarDefinition definition, CalendarEntry entry, CalendarEntry replacement) {
        List<String> readOnly = readOnly(definition, entry);
        List<String> changed = new ArrayList<>();
        if (readOnly.contains(TITLE) && !same(entry.getTitle(), replacement.getTitle())) {
            changed.add(TITLE);
        }
        if (readOnly.contains(TIME) && entry.timeDiffersFrom(replacement)) {
            changed.add(TIME);
        }
        if (readOnly.contains(LOCATION) && !same(entry.getLocation(), replacement.getLocation())) {
            changed.add(LOCATION);
        }
        if (readOnly.contains(CATEGORY) && !same(entry.getCategory(), replacement.getCategory())) {
            changed.add(CATEGORY);
        }
        if (!changed.isEmpty()) {
            throw new MappedFieldReadOnlyException(changed);
        }
    }

    private static EventSubscription.EntryTemplate template(CalendarDefinition definition, CalendarEntry entry) {
        return definition.getEventSubscriptions().stream()
                .filter(subscription -> subscription != null && subscription.id().equals(entry.getSourceSubscriptionId()))
                .map(EventSubscription::entry)
                .findFirst()
                .orElse(null);
    }

    private static boolean same(String current, String requested) {
        return Objects.equals(normal(current), normal(requested));
    }

    private static String normal(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
