package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.DateFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.MeasurementSystem;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.TimeFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import com.processpuzzle.orgadmin.usecases.inbound.exception.InvalidOrganizationSettingsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.ZoneId;

/** Only an administrator may write. The time zone is the one value checked beyond its type: a {@link ZoneId} must accept it. */
@Service
public class ReplaceOrganizationSettings {

    private final OrganizationDefaultsRepository repository;
    private final OrganizationGuard guard;

    ReplaceOrganizationSettings(OrganizationDefaultsRepository repository, OrganizationGuard guard) {
        this.repository = repository;
        this.guard = guard;
    }

    @Transactional
    public OrganizationDefaults execute(String orgKey, String timeZone, DateFormat dateFormat, TimeFormat timeFormat,
                                        MeasurementSystem measurementSystem, DayOfWeek firstDayOfWeek) {
        guard.requireAdministration(orgKey);
        String zone = validZone(timeZone);
        OrganizationDefaults defaults = repository.findById(orgKey).orElseGet(() -> new OrganizationDefaults(orgKey));
        defaults.replaceWith(zone, dateFormat, timeFormat, measurementSystem, firstDayOfWeek);
        return repository.saveAndFlush(defaults);
    }

    private static String validZone(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            return null;
        }
        String candidate = timeZone.trim();
        try {
            ZoneId.of(candidate);
        } catch (DateTimeException e) {
            throw new InvalidOrganizationSettingsException("'" + candidate + "' is not a time zone id.");
        }
        return candidate;
    }
}
