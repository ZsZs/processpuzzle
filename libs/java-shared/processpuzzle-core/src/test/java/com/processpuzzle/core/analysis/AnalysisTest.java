package com.processpuzzle.core.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AnalysisTest {

    private static Finding finding(String id) {
        return new Finding(id, "start", Finding.Severity.WARNING, "Late start", null, null, null, null, null, null);
    }

    @Test
    void absentPartsBecomeEmptyOnes() {
        Analysis analysis = new Analysis(null, null, null);

        assertThat(analysis.summary()).isEmpty();
        assertThat(analysis.findings()).isEmpty();
        assertThat(analysis.limitations()).isEmpty();
        assertThat(Analysis.empty()).isEqualTo(analysis);
    }

    @Test
    void findingIdsMustBeUniqueWithinAnAnalysis() {
        assertThatThrownBy(() -> new Analysis(Map.of(), List.of(finding("a"), finding("a")), List.of()))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFindingNeedsAnIdAndATitle() {
        assertThatThrownBy(() -> new Finding(" ", "c", null, "t", null, null, null, null, null, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Finding("a", "c", null, "", null, null, null, null, null, null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFindingCannotEndBeforeItBegins() {
        Instant start = Instant.parse("2026-12-19T10:00:00Z");

        assertThatThrownBy(() -> new Finding("a", "c", null, "t", null, null, start, start.minusSeconds(1), null, null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFindingDefaultsItsSeverityToInfoAndItsCollectionsToEmpty() {
        Finding finding = new Finding("a", null, null, "t", null, null, null, null, null, null);

        assertThat(finding.severity()).isEqualTo(Finding.Severity.INFO);
        assertThat(finding.category()).isEmpty();
        assertThat(finding.subjectIds()).isEmpty();
        assertThat(finding.detail()).isEmpty();
    }

    @Test
    void anImpactIsAFiniteNonNegativeAmountWithAUnit() {
        assertThat(new Finding.Impact(9.5, "s").unit()).isEqualTo("s");
        assertThatThrownBy(() -> new Finding.Impact(-1, "s")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Finding.Impact(Double.NaN, "s")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Finding.Impact(1, " ")).isInstanceOf(IllegalArgumentException.class);
    }
}
