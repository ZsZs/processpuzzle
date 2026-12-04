package com.processpuzzle.baseentity.instances.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ValidityPeriodTest {

    private static final ValidityPeriod JAN_TO_JUN = new ValidityPeriod(LocalDate.parse("2024-01-01"), LocalDate.parse("2024-06-30"));

    @Test
    void theLastDayIsIncluded_theDayAfterIsNot() {
        assertThat(JAN_TO_JUN.contains(LocalDate.parse("2024-06-30"))).isTrue();
        assertThat(JAN_TO_JUN.contains(LocalDate.parse("2024-07-01"))).isFalse();
        assertThat(JAN_TO_JUN.contains(LocalDate.parse("2023-12-31"))).isFalse();
    }

    @Test
    void anOpenEndedPeriodHasNoLastDay() {
        ValidityPeriod open = ValidityPeriod.of("2024-07-01", null);

        assertThat(open.contains(LocalDate.parse("2099-01-01"))).isTrue();
        assertThat(open.contains(LocalDate.parse("2024-06-30"))).isFalse();
    }

    @Test
    void periodsThatShareADayOverlap_adjacentOnesDoNot() {
        assertThat(JAN_TO_JUN.overlaps(ValidityPeriod.of("2024-06-30", null))).isTrue();
        assertThat(JAN_TO_JUN.overlaps(ValidityPeriod.of("2024-07-01", null))).isFalse();
        assertThat(JAN_TO_JUN.overlaps(ValidityPeriod.of("2023-01-01", "2024-01-01"))).isTrue();
        assertThat(JAN_TO_JUN.overlaps(ValidityPeriod.of("2023-01-01", "2023-12-31"))).isFalse();
    }

    @Test
    void anOpenEndedPeriodOverlapsEveryLaterOne() {
        ValidityPeriod open = ValidityPeriod.of("2024-07-01", null);

        assertThat(open.overlaps(ValidityPeriod.of("2030-01-01", "2030-01-02"))).isTrue();
        assertThat(open.overlaps(JAN_TO_JUN)).isFalse();
        assertThat(open.overlaps(ValidityPeriod.of("2024-06-01", null))).isTrue();
    }

    @Test
    void aPayloadWithoutAFirstDayHasNoPeriod() {
        assertThat(ValidityPeriod.of(null, "2024-06-30")).isNull();
    }

    @Test
    void aPeriodThatEndsBeforeItStartsIsRefused() {
        assertThatThrownBy(() -> ValidityPeriod.of("2024-06-30", "2024-01-01")).isInstanceOf(IllegalArgumentException.class);
    }
}
