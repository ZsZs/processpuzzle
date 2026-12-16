package com.processpuzzle.orgadmin.adapters.inbound;

import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.DateFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.MeasurementSystem;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.TimeFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import com.processpuzzle.orgadmin.model.OrganizationSettings;
import com.processpuzzle.orgadmin.usecases.inbound.FindOrganizationSettings;
import com.processpuzzle.orgadmin.usecases.inbound.ReplaceOrganizationSettings;
import com.processpuzzle.shared.event.OrganizationDeletedEvent;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrganizationSettingsEndpointTest {

    private static final String ORG = "globex";

    private final OrganizationDefaultsRepository repository = mock(OrganizationDefaultsRepository.class);
    private final FindOrganizationSettings find = mock(FindOrganizationSettings.class);
    private final ReplaceOrganizationSettings replace = mock(ReplaceOrganizationSettings.class);
    private final OrganizationSettingsEndpoint endpoint = new OrganizationSettingsEndpoint(find, replace);

    @Test
    void readsAnOrganizationWithNothingSavedAsAnEmptyBody() {
        when(find.execute(ORG)).thenReturn(new OrganizationDefaults(ORG));

        OrganizationSettings body = endpoint.getOrganizationSettings(ORG).getBody();

        assertThat(body).isNotNull();
        assertThat(body.getTimeZone()).isNull();
        assertThat(body.getDateFormat()).isNull();
        assertThat(body.getFirstDayOfWeek()).isNull();
    }

    @Test
    void writesEveryFieldAndAnswersWithTheStoredValues() {
        OrganizationDefaults stored = new OrganizationDefaults(ORG);
        stored.replaceWith("Europe/Berlin", DateFormat.YEAR_MONTH_DAY, TimeFormat.H12, MeasurementSystem.IMPERIAL, DayOfWeek.SUNDAY);
        when(replace.execute(ORG, "Europe/Berlin", DateFormat.YEAR_MONTH_DAY, TimeFormat.H12, MeasurementSystem.IMPERIAL,
                DayOfWeek.SUNDAY)).thenReturn(stored);
        OrganizationSettings request = new OrganizationSettings();
        request.setTimeZone("Europe/Berlin");
        request.setDateFormat(OrganizationSettings.DateFormatEnum.YEAR_MONTH_DAY);
        request.setTimeFormat(OrganizationSettings.TimeFormatEnum.H12);
        request.setMeasurementSystem(OrganizationSettings.MeasurementSystemEnum.IMPERIAL);
        request.setFirstDayOfWeek(OrganizationSettings.FirstDayOfWeekEnum.SUNDAY);

        OrganizationSettings body = endpoint.replaceOrganizationSettings(ORG, request).getBody();

        assertThat(body).isNotNull();
        assertThat(body.getTimeZone()).isEqualTo("Europe/Berlin");
        assertThat(body.getDateFormat()).isEqualTo(OrganizationSettings.DateFormatEnum.YEAR_MONTH_DAY);
        assertThat(body.getTimeFormat()).isEqualTo(OrganizationSettings.TimeFormatEnum.H12);
        assertThat(body.getMeasurementSystem()).isEqualTo(OrganizationSettings.MeasurementSystemEnum.IMPERIAL);
        assertThat(body.getFirstDayOfWeek()).isEqualTo(OrganizationSettings.FirstDayOfWeekEnum.SUNDAY);
    }

    @Test
    void anAbsentFieldReachesTheUseCaseAsNull() {
        when(replace.execute(ORG, null, null, null, null, null)).thenReturn(new OrganizationDefaults(ORG));

        OrganizationSettings body = endpoint.replaceOrganizationSettings(ORG, new OrganizationSettings()).getBody();

        assertThat(body).isNotNull();
        assertThat(body.getTimeZone()).isNull();
        verify(replace).execute(ORG, null, null, null, null, null);
    }

    @Test
    void erasingTheOrganizationDeletesItsRow() {
        new OrganizationSettingsCleaner(repository).onOrganizationDeleted(new OrganizationDeletedEvent(ORG));

        verify(repository).eraseByOrgKey(ORG);
    }
}
