package com.processpuzzle.orgadmin.usecases.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.DateFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.MeasurementSystem;
import com.processpuzzle.orgadmin.domain.OrganizationDefaults.TimeFormat;
import com.processpuzzle.orgadmin.domain.OrganizationDefaultsRepository;
import com.processpuzzle.orgadmin.usecases.inbound.exception.InvalidOrganizationSettingsException;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrganizationSettingsUseCasesTest {

    private static final String ORG = "globex";

    private final OrganizationDefaultsRepository repository = mock(OrganizationDefaultsRepository.class);
    private final OrganizationGuard guard = mock(OrganizationGuard.class);
    private final FindOrganizationSettings find = new FindOrganizationSettings(repository, guard);
    private final FindOrganizationTimeZone findZone = new FindOrganizationTimeZone(repository);
    private final ReplaceOrganizationSettings replace = new ReplaceOrganizationSettings(repository, guard);

    @Test
    void anOrganizationThatSavedNothingReadsAsEmptySettings() {
        when(repository.findById(ORG)).thenReturn(Optional.empty());

        OrganizationDefaults defaults = find.execute(ORG);

        assertThat(defaults.getOrgKey()).isEqualTo(ORG);
        assertThat(defaults.getTimeZone()).isNull();
        assertThat(findZone.execute(ORG)).isEmpty();
    }

    @Test
    void replaceStoresEveryFieldAndTrimsTheZone() {
        when(repository.findById(ORG)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(OrganizationDefaults.class))).thenAnswer(call -> call.getArgument(0));

        OrganizationDefaults saved = replace.execute(ORG, " Europe/Berlin ", DateFormat.DAY_MONTH_YEAR,
                TimeFormat.H24, MeasurementSystem.METRIC, DayOfWeek.MONDAY);

        assertThat(saved.getTimeZone()).isEqualTo("Europe/Berlin");
        assertThat(saved.getMeasurementSystem()).isEqualTo(MeasurementSystem.METRIC);
        assertThat(saved.getFirstDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
    }

    @Test
    void replaceClearsAFieldThatIsAbsent() {
        OrganizationDefaults existing = new OrganizationDefaults(ORG);
        existing.replaceWith("Europe/Berlin", null, null, null, null);
        when(repository.findById(ORG)).thenReturn(Optional.of(existing));
        when(repository.saveAndFlush(any(OrganizationDefaults.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(replace.execute(ORG, null, null, null, null, null).getTimeZone()).isNull();
    }

    @Test
    void aBlankTimeZoneIsStoredAsNone() {
        when(repository.findById(ORG)).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(OrganizationDefaults.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(replace.execute(ORG, "  ", null, null, null, null).getTimeZone()).isNull();
    }

    @Test
    void anUnknownTimeZoneIsRefusedAndNothingIsWritten() {
        assertThatThrownBy(() -> replace.execute(ORG, "Mars/Olympus", null, null, null, null))
                .isInstanceOf(InvalidOrganizationSettingsException.class)
                .hasMessageContaining("Mars/Olympus");

        verify(repository, never()).saveAndFlush(any(OrganizationDefaults.class));
    }

    @Test
    void writingNeedsAdministrationAndReadingOnlyMembership() {
        doThrow(new IllegalStateException("denied")).when(guard).requireAdministration(ORG);

        assertThatThrownBy(() -> replace.execute(ORG, null, null, null, null, null))
                .isInstanceOf(IllegalStateException.class);
        verify(repository, never()).saveAndFlush(any(OrganizationDefaults.class));

        find.execute(ORG);
        verify(guard).requireAccess(ORG);
    }
}
