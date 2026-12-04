package com.processpuzzle.baseentity.instances.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * The period a record of a validity type is valid for: from its first day to its last, both inclusive. A null last day
 * is open-ended. See {@code EntityValidity}.
 */
public record ValidityPeriod(LocalDate from, LocalDate to) {

    public ValidityPeriod {
        Objects.requireNonNull(from, "a period starts on a day");
        if (to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("a period ends before it starts: %s to %s".formatted(from, to));
        }
    }

    /** The period a payload's two day values make up, or null when it has no first day; an unparsable day is an error. */
    public static ValidityPeriod of(Object from, Object to) {
        if (from == null) {
            return null;
        }
        return new ValidityPeriod(LocalDate.parse(from.toString()), to == null ? null : LocalDate.parse(to.toString()));
    }

    public boolean contains(LocalDate day) {
        return !day.isBefore(from) && (to == null || !day.isAfter(to));
    }

    /** Whether the two periods share a day. */
    public boolean overlaps(ValidityPeriod other) {
        return (to == null || !other.from.isAfter(to)) && (other.to == null || !from.isAfter(other.to));
    }
}
