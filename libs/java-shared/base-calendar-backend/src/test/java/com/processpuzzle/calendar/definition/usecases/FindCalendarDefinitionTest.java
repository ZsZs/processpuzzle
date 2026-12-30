package com.processpuzzle.calendar.definition.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionTest;
import com.processpuzzle.calendar.definition.usecases.exception.AmbiguousCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionNotFoundException;
import com.processpuzzle.calendar.definition.usecases.inbound.FindCalendarDefinition;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationAccessDeniedException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FindCalendarDefinitionTest {

    private CalendarDefinitionRepository repository;
    private OrganizationGuard guard;
    private InstalledCalendarStarterLookupPort installedStarters;
    private FindCalendarDefinition find;

    @BeforeEach
    void setUp() {
        repository = mock(CalendarDefinitionRepository.class);
        guard = mock(OrganizationGuard.class);
        installedStarters = mock(InstalledCalendarStarterLookupPort.class);
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of());
        when(installedStarters.installedStarterIds("org-2")).thenReturn(List.of());
        find = new FindCalendarDefinition(repository, guard, installedStarters);
    }

    @Test
    void readingADraftNeedsTheDesignRightAndReadingTheReleasedRowOnlyMembership() {
        CalendarDefinition draft = CalendarDefinitionTest.definition("team-calendar");
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "team-calendar", Channel.DRAFT)).thenReturn(Optional.of(draft));
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "team-calendar", Channel.RELEASED)).thenReturn(Optional.of(draft));

        assertThat(find.find("org-1", "team-calendar", Channel.DRAFT)).isSameAs(draft);
        verify(guard).requireDesign("org-1");

        assertThat(find.find("org-1", "team-calendar", Channel.RELEASED)).isSameAs(draft);
        verify(guard).requireAccess("org-1");
    }

    @Test
    void anUnknownKeyIsNotFound() {
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "nope", Channel.DRAFT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> find.find("org-1", "nope", Channel.DRAFT)).isInstanceOf(CalendarDefinitionNotFoundException.class);
    }

    @Test
    void listsAnOrganizationsDefinitionsOfOneChannel() {
        CalendarDefinition draft = CalendarDefinitionTest.definition("team-calendar");
        when(repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc("org-1", Channel.RELEASED)).thenReturn(List.of(draft));

        assertThat(find.findAll("org-1", Channel.RELEASED)).containsExactly(draft);
    }

    @Test
    void refusesANonMemberOutright() {
        doThrow(new OrganizationAccessDeniedException("org-2")).when(guard).requireAccess("org-2");

        assertThatThrownBy(() -> find.findAll("org-2", Channel.RELEASED)).isInstanceOf(OrganizationAccessDeniedException.class);
    }

    @Test
    void theReleasedLookupForInternalCallersToleratesAMissingKeyAndRow() {
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "gone", Channel.RELEASED)).thenReturn(Optional.empty());

        assertThat(find.released("org-1", null)).isEmpty();
        assertThat(find.released("org-1", "gone")).isEmpty();
    }

    @Test
    void installedStarterDefinitionIsResolvedBeforeAnOrganizationShadow() {
        CalendarDefinition shared = CalendarDefinition.starterOwned("sail-race-control", "public-events", Channel.RELEASED);
        CalendarDefinition tenantCopy = CalendarDefinitionTest.definition("public-events");
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control")).thenReturn(List.of(shared));
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "public-events", Channel.RELEASED))
                .thenReturn(Optional.of(tenantCopy));

        assertThat(find.find("org-1", "public-events", Channel.RELEASED)).isSameAs(shared);
        verify(guard).requireAccess("org-1");
    }

    @Test
    void twoOrganizationsWithTheStarterResolveTheSameSharedReleasedRow() {
        CalendarDefinition shared = CalendarDefinition.starterOwned(
                "sail-race-control", "public-events", Channel.RELEASED);
        when(installedStarters.installedStarterIds("org-a")).thenReturn(List.of("sail-race-control"));
        when(installedStarters.installedStarterIds("org-b")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control")).thenReturn(List.of(shared));

        assertThat(find.find("org-a", "public-events", Channel.RELEASED)).isSameAs(shared);
        assertThat(find.find("org-b", "public-events", Channel.RELEASED)).isSameAs(shared);

        verify(repository, never()).findByOrgKeyAndDefinitionKeyAndChannel(any(), any(), any());
        verify(guard).requireAccess("org-a");
        verify(guard).requireAccess("org-b");
    }

    @Test
    void anOrganizationWithoutTheStarterCannotResolveItsSharedDefinition() {
        assertThatThrownBy(() -> find.find("org-1", "public-events", Channel.RELEASED))
                .isInstanceOf(CalendarDefinitionNotFoundException.class);
        verify(repository, never()).findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control");
    }

    @Test
    void listsSharedDefinitionsAndKeepsOrganizationDefinitionsForOtherKeys() {
        CalendarDefinition shared = CalendarDefinition.starterOwned("sail-race-control", "public-events", Channel.RELEASED);
        CalendarDefinition tenant = CalendarDefinitionTest.definition("team-calendar");
        CalendarDefinition shadow = CalendarDefinitionTest.definition("public-events");
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control")).thenReturn(List.of(shared));
        when(repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc("org-1", Channel.RELEASED))
                .thenReturn(List.of(tenant, shadow));

        assertThat(find.findAll("org-1", Channel.RELEASED)).containsExactly(shared, tenant);
    }

    @Test
    void refusesToChooseBetweenTwoInstalledStartersWithTheSameKey() {
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("starter-a", "starter-b"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "starter-a"))
                .thenReturn(List.of(CalendarDefinition.starterOwned("starter-a", "public-events", Channel.RELEASED)));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "starter-b"))
                .thenReturn(List.of(CalendarDefinition.starterOwned("starter-b", "public-events", Channel.RELEASED)));

        assertThatThrownBy(() -> find.find("org-1", "public-events", Channel.RELEASED))
                .isInstanceOf(AmbiguousCalendarDefinitionException.class);
    }

    @Test
    void aStarterDraftMasksALegacyTenantReleasedCopyUntilTheStarterPublishes() {
        CalendarDefinition starterDraft = CalendarDefinition.starterOwned(
                "sail-race-control", "public-events", Channel.DRAFT);
        CalendarDefinition tenantRelease = CalendarDefinitionTest.definition("public-events");
        tenantRelease.setChannel(Channel.RELEASED);
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control")).thenReturn(List.of(starterDraft));
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "public-events", Channel.RELEASED))
                .thenReturn(Optional.of(tenantRelease));

        assertThatThrownBy(() -> find.find("org-1", "public-events", Channel.RELEASED))
                .isInstanceOf(CalendarDefinitionNotFoundException.class);
    }

    @Test
    void findAllRejectsDuplicateKeysAcrossInstalledStarterCatalogs() {
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("starter-a", "starter-b"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "starter-a"))
                .thenReturn(List.of(CalendarDefinition.starterOwned("starter-a", "public-events", Channel.RELEASED)));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "starter-b"))
                .thenReturn(List.of(CalendarDefinition.starterOwned("starter-b", "public-events", Channel.RELEASED)));

        assertThatThrownBy(() -> find.findAll("org-1", Channel.RELEASED))
                .isInstanceOf(AmbiguousCalendarDefinitionException.class);
    }

    @Test
    void locksTheReleasedStarterDefinitionUsingItsOwnerIdentity() {
        CalendarDefinition shared = CalendarDefinition.starterOwned(
                "sail-race-control", "public-events", Channel.RELEASED);
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control")).thenReturn(List.of(shared));

        find.lockReleased("org-1", "public-events");

        verify(repository).lockReleased(CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events");
    }

    @Test
    void starterOwnsKeyIncludesReleasedDefinitionsAndReturnsFalseWithoutInstalledStarters() {
        CalendarDefinition released = CalendarDefinition.starterOwned(
                "sail-race-control", "public-events", Channel.RELEASED);
        when(installedStarters.installedStarterIds("org-1")).thenReturn(List.of("sail-race-control"));
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.DRAFT))
                .thenReturn(Optional.empty());
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.RELEASED))
                .thenReturn(Optional.of(released));

        assertThat(find.starterOwnsKey("org-1", "public-events")).isTrue();
        assertThat(find.starterOwnsKey("org-2", "public-events")).isFalse();
    }
}
