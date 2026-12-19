package com.processpuzzle.core.analysis;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One thing the analysis found: a measured fact with a cause, sized so findings can be ranked and compared.
 *
 * @param id         identifies the finding within its analysis; what a reply cites and a UI links to
 * @param category   the provider's own grouping, such as {@code start} or {@code stalled-deal}
 * @param severity   how much it matters to the user
 * @param title      one line saying what was found
 * @param cause      the likely cause as the provider's rules determined it, or {@code null} when unknown
 * @param impact     how much it cost or is worth, or {@code null} when it cannot be sized
 * @param from       when it began, or {@code null} when it has no point in time
 * @param to         when it ended, or {@code null} for a point in time or no time
 * @param subjectIds the objects it concerns (boats, accounts), by the ids the provider uses
 * @param detail     the numbers behind it, by name, as display text
 */
public record Finding(String id, String category, Severity severity, String title, String cause, Impact impact,
                      Instant from, Instant to, List<String> subjectIds, Map<String, String> detail) {

    public Finding {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("A finding needs an id");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("A finding needs a title");
        }
        category = category == null ? "" : category;
        severity = severity == null ? Severity.INFO : severity;
        subjectIds = subjectIds == null ? List.of() : List.copyOf(subjectIds);
        detail = detail == null ? Map.of() : Map.copyOf(detail);
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("A finding cannot end before it begins");
        }
    }

    /** How much a finding matters; {@code INFO} is context, such as a limit of the data. */
    public enum Severity {
        INFO, WARNING, ERROR
    }

    /**
     * The size of a finding.
     *
     * @param value the amount, never negative; the direction is in the finding's title
     * @param unit  what it is measured in, such as {@code s}, {@code m} or {@code EUR}
     */
    public record Impact(double value, String unit) {

        public Impact {
            if (value < 0 || Double.isNaN(value) || Double.isInfinite(value)) {
                throw new IllegalArgumentException("An impact is a finite amount, not negative");
            }
            if (unit == null || unit.isBlank()) {
                throw new IllegalArgumentException("An impact needs a unit");
            }
        }
    }
}
