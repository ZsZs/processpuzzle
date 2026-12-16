package com.processpuzzle.orgadmin.adapters.inbound;

import com.processpuzzle.core.logging.LogClass;
import com.processpuzzle.orgadmin.api.OrganizationSettingsApi;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.DateFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.MeasurementSystem;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.TimeFormat;
import com.processpuzzle.orgadmin.model.OrganizationSettings;
import com.processpuzzle.orgadmin.usecases.inbound.FindOrganizationSettings;
import com.processpuzzle.orgadmin.usecases.inbound.ReplaceOrganizationSettings;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.time.DayOfWeek;

/** REST adapter for the organization's defaults. Both answers carry the settings as stored. */
@RestController
@LogClass
public class OrganizationSettingsEndpoint implements OrganizationSettingsApi {

    private final FindOrganizationSettings findSettings;
    private final ReplaceOrganizationSettings replaceSettings;

    public OrganizationSettingsEndpoint(FindOrganizationSettings findSettings,
                                        ReplaceOrganizationSettings replaceSettings) {
        this.findSettings = findSettings;
        this.replaceSettings = replaceSettings;
    }

    @Override
    public ResponseEntity<OrganizationSettings> getOrganizationSettings(String orgKey) {
        return ResponseEntity.ok(toModel(findSettings.execute(orgKey)));
    }

    @Override
    public ResponseEntity<OrganizationSettings> replaceOrganizationSettings(String orgKey, OrganizationSettings body) {
        OrganizationDefaults stored = replaceSettings.execute(orgKey, body.getTimeZone(),
                body.getDateFormat() == null ? null : DateFormat.valueOf(body.getDateFormat().name()),
                body.getTimeFormat() == null ? null : TimeFormat.valueOf(body.getTimeFormat().name()),
                body.getMeasurementSystem() == null ? null : MeasurementSystem.valueOf(body.getMeasurementSystem().name()),
                body.getFirstDayOfWeek() == null ? null : DayOfWeek.valueOf(body.getFirstDayOfWeek().name()));
        return ResponseEntity.ok(toModel(stored));
    }

    private static OrganizationSettings toModel(OrganizationDefaults defaults) {
        OrganizationSettings model = new OrganizationSettings();
        model.setTimeZone(defaults.getTimeZone());
        if (defaults.getDateFormat() != null) {
            model.setDateFormat(OrganizationSettings.DateFormatEnum.valueOf(defaults.getDateFormat().name()));
        }
        if (defaults.getTimeFormat() != null) {
            model.setTimeFormat(OrganizationSettings.TimeFormatEnum.valueOf(defaults.getTimeFormat().name()));
        }
        if (defaults.getMeasurementSystem() != null) {
            model.setMeasurementSystem(OrganizationSettings.MeasurementSystemEnum.valueOf(defaults.getMeasurementSystem().name()));
        }
        if (defaults.getFirstDayOfWeek() != null) {
            model.setFirstDayOfWeek(OrganizationSettings.FirstDayOfWeekEnum.valueOf(defaults.getFirstDayOfWeek().name()));
        }
        return model;
    }
}
