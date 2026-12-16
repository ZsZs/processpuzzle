package com.processpuzzle.orgadmin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.DayOfWeek;
import java.time.Instant;

/**
 * The defaults one organization's application works in. One row per tenant, keyed by {@code orgKey} alone; a tenant
 * that never saved any has no row, and every field is nullable for "the application default applies".
 */
@Entity
@Table(name = "organization_settings")
public class OrganizationDefaults {

    public enum DateFormat { DAY_MONTH_YEAR, MONTH_DAY_YEAR, YEAR_MONTH_DAY }

    public enum TimeFormat { H24, H12 }

    public enum MeasurementSystem { METRIC, IMPERIAL }

    @Id
    @Column(name = "org_key", length = 63)
    private String orgKey;

    /** IANA zone id, validated by the use case before it is stored. */
    @Column(name = "time_zone", length = 64)
    private String timeZone;

    @Enumerated(EnumType.STRING)
    @Column(name = "date_format", length = 20)
    private DateFormat dateFormat;

    @Enumerated(EnumType.STRING)
    @Column(name = "time_format", length = 10)
    private TimeFormat timeFormat;

    @Enumerated(EnumType.STRING)
    @Column(name = "measurement_system", length = 10)
    private MeasurementSystem measurementSystem;

    @Enumerated(EnumType.STRING)
    @Column(name = "first_day_of_week", length = 10)
    private DayOfWeek firstDayOfWeek;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrganizationDefaults() {
        // required by JPA
    }

    public OrganizationDefaults(String orgKey) {
        this.orgKey = orgKey;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public void replaceWith(String timeZone, DateFormat dateFormat, TimeFormat timeFormat,
                            MeasurementSystem measurementSystem, DayOfWeek firstDayOfWeek) {
        this.timeZone = timeZone;
        this.dateFormat = dateFormat;
        this.timeFormat = timeFormat;
        this.measurementSystem = measurementSystem;
        this.firstDayOfWeek = firstDayOfWeek;
    }

    public String getOrgKey() {
        return orgKey;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public DateFormat getDateFormat() {
        return dateFormat;
    }

    public TimeFormat getTimeFormat() {
        return timeFormat;
    }

    public MeasurementSystem getMeasurementSystem() {
        return measurementSystem;
    }

    public DayOfWeek getFirstDayOfWeek() {
        return firstDayOfWeek;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
