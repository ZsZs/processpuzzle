package com.processpuzzle.core.analysis;

import java.util.List;
import java.util.Map;

/**
 * The result of one analysis, in terms no domain owns: a few headline facts, findings in the order the provider
 * ranks them (most important first), and what the data could not support.
 *
 * @param summary     headline facts by name, such as {@code fleetSize} or {@code openDeals}; values are display text
 * @param findings    the findings, most important first
 * @param limitations what the data could not tell, so the model can say so instead of guessing
 */
public record Analysis(Map<String, String> summary, List<Finding> findings, List<String> limitations) {

    public Analysis {
        summary = summary == null ? Map.of() : Map.copyOf(summary);
        findings = findings == null ? List.of() : List.copyOf(findings);
        limitations = limitations == null ? List.of() : List.copyOf(limitations);
        long distinct = findings.stream().map(Finding::id).distinct().count();
        if (distinct != findings.size()) {
            throw new IllegalArgumentException("Finding ids must be unique within an analysis");
        }
    }

    public static Analysis empty() {
        return new Analysis(Map.of(), List.of(), List.of());
    }
}
