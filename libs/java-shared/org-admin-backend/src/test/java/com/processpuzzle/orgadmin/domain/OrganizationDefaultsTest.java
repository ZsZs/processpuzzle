package com.processpuzzle.orgadmin.domain;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;

import static org.assertj.core.api.Assertions.assertThat;

class OrganizationDefaultsTest {

    @Test
    void aRowRemembersWhenItWasWrittenAndWhatItHolds() {
        OrganizationDefaults defaults = new OrganizationDefaults("globex");
        defaults.replaceWith("UTC", OrganizationDefaults.DateFormat.MONTH_DAY_YEAR, OrganizationDefaults.TimeFormat.H24,
                OrganizationDefaults.MeasurementSystem.METRIC, DayOfWeek.MONDAY);
        defaults.touch();

        assertThat(defaults.getUpdatedAt()).isNotNull();
        assertThat(defaults.getOrgKey()).isEqualTo("globex");
        assertThat(defaults.getDateFormat()).isEqualTo(OrganizationDefaults.DateFormat.MONTH_DAY_YEAR);
        assertThat(defaults.getTimeFormat()).isEqualTo(OrganizationDefaults.TimeFormat.H24);
        assertThat(defaults.getMeasurementSystem()).isEqualTo(OrganizationDefaults.MeasurementSystem.METRIC);
        assertThat(defaults.getFirstDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    }
}
