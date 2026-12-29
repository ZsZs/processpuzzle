package com.processpuzzle.calendar.definition.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionAccessDeniedException;
import com.processpuzzle.calendar.definition.usecases.exception.AmbiguousCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.inbound.EventSubscriptionCheck;
import com.processpuzzle.calendar.definition.usecases.inbound.StarterCalendarDefinitions;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import com.processpuzzle.calendar.definition.usecases.exception.InvalidCalendarDefinitionException;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class StarterCalendarDefinitionsTest {

    private CalendarDefinitionRepository repository;
    private CurrentPrincipal principal;
    private InstalledCalendarStarterLookupPort installedStarters;
    private EventSubscriptionCheck eventSubscriptions;
    private OrganizationGuard guard;
    private StarterCalendarDefinitions definitions;

    @BeforeEach
    void setUp() {
        repository = mock(CalendarDefinitionRepository.class);
        principal = mock(CurrentPrincipal.class);
        installedStarters = mock(InstalledCalendarStarterLookupPort.class);
        eventSubscriptions = mock(EventSubscriptionCheck.class);
        guard = mock(OrganizationGuard.class);
        when(installedStarters.organizationsUsingStarter("sail-race-control")).thenReturn(List.of());
        when(principal.isPlatformAdmin()).thenReturn(true);
        when(repository.save(any(CalendarDefinition.class))).thenAnswer(invocation -> invocation.getArgument(0));
        definitions = new StarterCalendarDefinitions(repository, principal, installedStarters, eventSubscriptions, guard);
    }

    @Test
    void refusesStarterCatalogManagementForTenantDesigners() {
        when(principal.isPlatformAdmin()).thenReturn(false);

        assertThatThrownBy(() -> definitions.findAll("sail-race-control", Channel.DRAFT))
                .isInstanceOf(CalendarDefinitionAccessDeniedException.class);
        verify(repository, never()).findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(any(), any(), any());
    }

    @Test
    void createsAndValidatesADraftUnderTheStarterOwner() {
        CalendarDefinition desired = CalendarDefinition.builder().name("Public events").build();
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.DRAFT))
                .thenReturn(Optional.empty());

        CalendarDefinition saved = definitions.save("sail-race-control", "public-events", desired);

        assertThat(saved.getOwnerScope()).isEqualTo(CalendarDefinitionOwnerScope.STARTER);
        assertThat(saved.getOwnerId()).isEqualTo("sail-race-control");
        assertThat(saved.getOrgKey()).isNull();
        assertThat(saved.getDefinitionKey()).isEqualTo("public-events");
        assertThat(saved.getChannel()).isEqualTo(Channel.DRAFT);
        verify(repository).save(saved);
    }

    @Test
    void releasesStarterDraftsAndRemovesReleasedRowsWithoutDrafts() {
        CalendarDefinition draft = CalendarDefinition.starterOwned("sail-race-control", "public-events", Channel.DRAFT);
        draft.setName("Public events");
        CalendarDefinition obsolete = CalendarDefinition.starterOwned("sail-race-control", "old-events", Channel.RELEASED);
        obsolete.setName("Old events");
        when(repository.findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", Channel.DRAFT)).thenReturn(List.of(draft));
        when(repository.findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", Channel.RELEASED)).thenReturn(List.of(obsolete));

        definitions.release("sail-race-control");

        ArgumentCaptor<CalendarDefinition> released = ArgumentCaptor.forClass(CalendarDefinition.class);
        verify(repository).save(released.capture());
        assertThat(released.getValue().getOwnerScope()).isEqualTo(CalendarDefinitionOwnerScope.STARTER);
        assertThat(released.getValue().getOwnerId()).isEqualTo("sail-race-control");
        assertThat(released.getValue().getChannel()).isEqualTo(Channel.RELEASED);
        verify(repository).deleteAll(List.of(obsolete));
    }

    @Test
    void refusesToSaveAStarterDraftThatDoesNotMatchAnInstalledOrganizationEventCatalog() {
        CalendarDefinition desired = CalendarDefinition.builder().name("Public events").build();
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.DRAFT))
                .thenReturn(Optional.empty());
        when(installedStarters.organizationsUsingStarter("sail-race-control")).thenReturn(List.of("org-a"));
        when(eventSubscriptions.violations(eq("org-a"), any(CalendarDefinition.class))).thenReturn(List.of("missing event"));

        assertThatThrownBy(() -> definitions.save("sail-race-control", "public-events", desired))
                .isInstanceOf(InvalidCalendarDefinitionException.class);

        verify(repository, never()).save(any(CalendarDefinition.class));
    }

    @Test
    void refusesToReleaseAKeyAlreadyOwnedByAnotherInstalledStarter() {
        CalendarDefinition draft = CalendarDefinition.starterOwned("sail-race-control", "public-events", Channel.DRAFT);
        draft.setName("Public events");
        CalendarDefinition conflict = CalendarDefinition.starterOwned("other-starter", "public-events", Channel.DRAFT);
        conflict.setName("Other events");
        when(repository.findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", Channel.DRAFT)).thenReturn(List.of(draft));
        when(installedStarters.organizationsUsingStarter("sail-race-control")).thenReturn(List.of("org-a"));
        when(installedStarters.installedStarterIds("org-a")).thenReturn(List.of("sail-race-control", "other-starter"));
        when(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, "other-starter")).thenReturn(List.of(conflict));

        assertThatThrownBy(() -> definitions.release("sail-race-control"))
                .isInstanceOf(AmbiguousCalendarDefinitionException.class);

        verify(repository, never()).save(any(CalendarDefinition.class));
    }
}