package com.processpuzzle.calendar.definition.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A calendar's reaction to one catalogued event (docs/calendar/base-calendar-design-plan.md §15): an {@link Action#UPSERT}
 * creates or updates the derived entry of the event's subject, an {@link Action#CANCEL} marks the derived entry that
 * the {@code target} subscription created as cancelled.
 *
 * @param id     unique within the calendar definition
 * @param event  the catalogued event id this subscription listens to
 * @param action what the occurrence does to the calendar
 * @param entry  UPSERT only: the entry the occurrence creates or updates
 * @param target CANCEL only: the id of the UPSERT subscription whose entries it cancels
 */
public record EventSubscription(String id, String event, Action action, EntryTemplate entry, String target) {

    /** What an occurrence does to the calendar. */
    public enum Action {
        UPSERT, CANCEL
    }

    /** The entry an UPSERT writes. The time fields follow {@link #kind}: instants for TIMED, dates for ALL_DAY. */
    public record EntryTemplate(EntryKindName kind, Mapping title, Mapping start, Mapping end, Mapping category,
                                Mapping location, boolean reference) {

        public EntryTemplate {
            kind = kind == null ? EntryKindName.TIMED : kind;
        }
    }

    /** The two kinds an event can book: TIMED or ALL_DAY. RECURRING is not an event's product. */
    public enum EntryKindName {
        TIMED, ALL_DAY
    }

    /**
     * A field's value: the value of a parameter the event declares, or a literal. Exactly one of the two is set.
     *
     * @param param   the name of a declared parameter of the event
     * @param literal a fixed value
     */
    public record Mapping(String param, String literal) {

        /**
         * Whether the mapping names a parameter (rather than a literal). Derived, so not serialized: a stored
         * {@code parameter} property would not read back.
         */
        @JsonIgnore
        public boolean isParameter() {
            return param != null && !param.isBlank();
        }

        /** Exactly one of {@code param} and {@code literal} is set. Derived, so not serialized. */
        @JsonIgnore
        public boolean isWellFormed() {
            return isParameter() != (literal != null);
        }
    }

    /** Structure only; whether the events and parameters exist is checked at release, against the catalog. */
    public static final Pattern ID_PATTERN = Pattern.compile("^[a-z][a-z0-9-]*$");

    /** @return the structural violations of this subscription, empty when it is well-formed */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            errors.add("subscription id must be lower-case words joined by hyphens");
        }
        if (event == null || event.isBlank()) {
            errors.add("subscription '%s' needs an 'event'".formatted(id));
        }
        if (action == null) {
            errors.add("subscription '%s' needs an 'action' (UPSERT or CANCEL)".formatted(id));
            return errors;
        }
        if (action == Action.UPSERT) {
            validateUpsert(errors);
        } else if (target == null || target.isBlank()) {
            errors.add("CANCEL subscription '%s' needs a 'target'".formatted(id));
        }
        return errors;
    }

    private void validateUpsert(List<String> errors) {
        if (entry == null) {
            errors.add("UPSERT subscription '%s' needs an 'entry'".formatted(id));
            return;
        }
        if (!isSet(entry.title())) {
            errors.add("subscription '%s' needs a 'title'".formatted(id));
        }
        if (!isSet(entry.start()) || !isSet(entry.end())) {
            errors.add("subscription '%s' needs 'start' and 'end'".formatted(id));
        }
        // Arrays.asList, not List.of: an omitted optional field is null here.
        List<Mapping> mappings = Arrays.asList(entry.title(), entry.start(), entry.end(), entry.category(),
                entry.location());
        for (Mapping mapping : mappings) {
            if (mapping != null && !mapping.isWellFormed()) {
                errors.add("subscription '%s': a field names either a 'param' or a 'literal', not both or neither"
                        .formatted(id));
            }
        }
        if (target != null && !target.isBlank()) {
            errors.add("UPSERT subscription '%s' names a 'target', which only CANCEL takes".formatted(id));
        }
    }

    private static boolean isSet(Mapping mapping) {
        return mapping != null && mapping.isWellFormed();
    }
}
