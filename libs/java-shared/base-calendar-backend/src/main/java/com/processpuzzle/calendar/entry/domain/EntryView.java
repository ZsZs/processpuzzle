package com.processpuzzle.calendar.entry.domain;

import java.util.List;

/**
 * An entry as one caller sees it: the stored entry plus what that caller is allowed to read of it and do with it.
 * The endpoint's mapper hides the fields of a {@code busy} view; the use case that builds it decides, so the rule
 * lives in one place. {@code mappedFields} are the fields a person may not change by hand, for a derived entry.
 */
public record EntryView(CalendarEntry entry, boolean busy, boolean mine, boolean canEdit, boolean invited, boolean canRespond,
                        List<String> mappedFields) {

    /** A view of an entry a person booked: nothing is read-only. */
    public EntryView(CalendarEntry entry, boolean busy, boolean mine, boolean canEdit, boolean invited, boolean canRespond) {
        this(entry, busy, mine, canEdit, invited, canRespond, List.of());
    }
}
