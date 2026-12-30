package com.processpuzzle.calendar.definition.usecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.CalendarVisibility;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.PublicDetail;
import com.processpuzzle.calendar.definition.usecases.inbound.EventSubscriptionCheck;
import com.processpuzzle.calendar.definition.usecases.inbound.ImportCalendarDefinitions;
import com.processpuzzle.calendar.definition.usecases.inbound.ImportOutcome;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

class ImportCalendarDefinitionsTest {

    private static final String TWO = """
            calendar-definitions:
              - key: team-calendar
                name: Team calendar
              - key: meeting-room-a
                name: Meeting room A
                kind: RESOURCE
                visibility: ROLES
                readRoles: [staff]
                bookRoles: [staff]
                manageRoles: [office-admin]
                publicDetail: FULL
                allowedKinds: [TIMED]
                capacity: 2
                slotMinutes: 30
                minDurationMinutes: 30
                maxDurationMinutes: 480
                horizonDays: 180
            """;

    private CalendarDefinitionRepository repository;
    private ImportCalendarDefinitions importer;

    @BeforeEach
    void setUp() {
        repository = mock(CalendarDefinitionRepository.class);
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel(any(), any(), any())).thenReturn(Optional.empty());
        importer = new ImportCalendarDefinitions(repository, noCatalog());
    }

    /** A host without an event catalog: the subscriptions are not checked against one. */
    @SuppressWarnings("unchecked")
    static EventSubscriptionCheck noCatalog() {
        return new EventSubscriptionCheck(mock(ObjectProvider.class));
    }

    private ImportOutcome run(String yaml, boolean release) throws IOException {
        return importer.execute("org-1", new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), release);
    }

    private ImportOutcome runStarter(String starterId, String yaml, boolean release) throws IOException {
        return importer.executeStarter(starterId,
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), release);
    }

    @Test
    void createsTheDraftsWithTheCautiousDefaultsAndTheListedFields() throws IOException {
        ImportOutcome outcome = run(TWO, false);

        assertThat(outcome.created()).isEqualTo(2);
        assertThat(outcome.updated()).isZero();
        assertThat(outcome.written()).containsExactly("team-calendar", "meeting-room-a");
        ArgumentCaptor<CalendarDefinition> saved = ArgumentCaptor.forClass(CalendarDefinition.class);
        verify(repository, times(2)).save(saved.capture());

        CalendarDefinition team = saved.getAllValues().get(0);
        assertThat(team.getChannel()).isEqualTo(Channel.DRAFT);
        assertThat(team.getKind()).isEqualTo(CalendarKind.TEAM);
        assertThat(team.getVisibility()).isEqualTo(CalendarVisibility.AUTHENTICATED);
        assertThat(team.getPublicDetail()).isEqualTo(PublicDetail.BUSY_ONLY);

        CalendarDefinition room = saved.getAllValues().get(1);
        assertThat(room.getKind()).isEqualTo(CalendarKind.RESOURCE);
        assertThat(room.getVisibility()).isEqualTo(CalendarVisibility.ROLES);
        assertThat(room.getReadRoles()).containsExactly("staff");
        assertThat(room.getBookRoles()).containsExactly("staff");
        assertThat(room.getManageRoles()).containsExactly("office-admin");
        assertThat(room.getPublicDetail()).isEqualTo(PublicDetail.FULL);
        assertThat(room.getAllowedKinds()).containsExactly(EntryKind.TIMED);
        assertThat(room.getCapacity()).isEqualTo(2);
        assertThat(room.getSlotMinutes()).isEqualTo(30);
        assertThat(room.getMinDurationMinutes()).isEqualTo(30);
        assertThat(room.getMaxDurationMinutes()).isEqualTo(480);
        assertThat(room.getHorizonDays()).isEqualTo(180);
    }

    @Test
    void alsoWritesTheReleasedRowsWhenAskedTo() throws IOException {
        run(TWO, true);

        ArgumentCaptor<CalendarDefinition> saved = ArgumentCaptor.forClass(CalendarDefinition.class);
        verify(repository, times(4)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(CalendarDefinition::getChannel)
                .containsExactly(Channel.DRAFT, Channel.RELEASED, Channel.DRAFT, Channel.RELEASED);
    }

    @Test
    void replacesAnExistingRowInsteadOfRejectingIt() throws IOException {
        CalendarDefinition existing = CalendarDefinition.builder().orgKey("org-1").definitionKey("team-calendar").name("Old").build();
        when(repository.findByOrgKeyAndDefinitionKeyAndChannel("org-1", "team-calendar", Channel.DRAFT)).thenReturn(Optional.of(existing));

        ImportOutcome outcome = run(TWO, false);

        assertThat(outcome.created()).isEqualTo(1);
        assertThat(outcome.updated()).isEqualTo(1);
        assertThat(outcome.updatedKeys()).containsExactly("team-calendar");
        assertThat(existing.getName()).isEqualTo("Team calendar");
    }

    @Test
    void isAllOrNothingAndReportsEveryProblem() throws IOException {
        ImportOutcome outcome = run("""
                calendar-definitions:
                  - key: ok-one
                    name: Fine
                  - key: Bad Key
                    name: Broken
                  - key: ok-one
                    name: Twice
                  - key: public-without-name
                  - key: roles-without-roles
                    name: Roles
                    visibility: ROLES
                """, true);

        assertThat(outcome.errors()).hasSize(4)
                .anyMatch(error -> error.contains("'Bad Key'"))
                .anyMatch(error -> error.contains("Duplicate key"))
                .anyMatch(error -> error.contains("'public-without-name'") && error.contains("'name'"))
                .anyMatch(error -> error.contains("'roles-without-roles'") && error.contains("read role"));
        assertThat(outcome.written()).isEmpty();
        verify(repository, never()).save(any());
    }

    @Test
    void anEmptyFileOrOneWithoutTheListImportsNothing() throws IOException {
        assertThat(run("", true).written()).isEmpty();
        assertThat(run("other: 1\n", true).written()).isEmpty();
        assertThat(run("calendar-definitions: []\n", true)).isEqualTo(new ImportOutcome(0, 0, List.of(), List.of()));
        verify(repository, never()).save(any());
    }

    @Test
    void removesTheDraftsOfAnOrganization() {
        CalendarDefinition draft = CalendarDefinition.builder().orgKey("org-1").definitionKey("team-calendar").name("Team").build();
        when(repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc("org-1", Channel.DRAFT)).thenReturn(List.of(draft));

        assertThat(importer.removeAll("org-1")).containsExactly("team-calendar");
        verify(repository).deleteAll(List.of(draft));
    }

    @Test
    void importsStarterCalendarDefinitionsOnceAndUpdatesBothSharedChannelsIdempotently() throws IOException {
        Map<Channel, CalendarDefinition> stored = new HashMap<>();
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.DRAFT))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get(Channel.DRAFT)));
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "sail-race-control", "public-events", Channel.RELEASED))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get(Channel.RELEASED)));
        org.mockito.Mockito.doAnswer(invocation -> {
            CalendarDefinition definition = invocation.getArgument(0);
            stored.put(definition.getChannel(), definition);
            return definition;
        }).when(repository).save(any(CalendarDefinition.class));
        InstalledCalendarStarterLookupPort installedStarters = mock(InstalledCalendarStarterLookupPort.class);
        when(installedStarters.organizationsUsingStarter("sail-race-control")).thenReturn(List.of("org-a"));
        when(installedStarters.installedStarterIds("org-a")).thenReturn(List.of("sail-race-control"));
        OrganizationGuard guard = mock(OrganizationGuard.class);
        ImportCalendarDefinitions starterImporter = new ImportCalendarDefinitions(
                repository, noCatalog(), installedStarters, guard);
        String yaml = "calendar-definitions:\n  - key: public-events\n    name: Public events\n";

        ImportOutcome first = starterImporter.executeStarter("sail-race-control",
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), true);
        ImportOutcome second = starterImporter.executeStarter("sail-race-control",
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), true);

        assertThat(first.created()).isEqualTo(1);
        assertThat(second.updated()).isEqualTo(1);
        assertThat(stored).containsKeys(Channel.DRAFT, Channel.RELEASED);
        assertThat(stored.values()).allSatisfy(definition -> {
            assertThat(definition.getOwnerScope()).isEqualTo(CalendarDefinitionOwnerScope.STARTER);
            assertThat(definition.getOwnerId()).isEqualTo("sail-race-control");
            assertThat(definition.getOrgKey()).isNull();
        });
        verify(guard, times(2)).declareRoles("org-a", "starter calendar definition 'public-events'", Set.of());
    }

    @Test
    void rejectsDuplicateKeysInStarterContentWithoutWritingAnyRows() throws IOException {
        ImportOutcome outcome = runStarter("sail-race-control", """
                calendar-definitions:
                  - key: public-events
                    name: Public events
                  - key: public-events
                    name: Duplicate events
                """, true);

        assertThat(outcome.errors()).anyMatch(error -> error.contains("Duplicate key"));
        verify(repository, never()).save(any(CalendarDefinition.class));
    }

    @Test
    void starterImportWithoutInstalledOrganizationsNeedsNoRoleGuard() throws IOException {
        ImportOutcome outcome = runStarter("sail-race-control", """
                calendar-definitions:
                  - key: public-events
                    name: Public events
                """, false);

        assertThat(outcome.created()).isEqualTo(1);
        assertThat(outcome.written()).containsExactly("public-events");
        ArgumentCaptor<CalendarDefinition> saved = ArgumentCaptor.forClass(CalendarDefinition.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getOwnerScope()).isEqualTo(CalendarDefinitionOwnerScope.STARTER);
        assertThat(saved.getValue().getChannel()).isEqualTo(Channel.DRAFT);
    }

    @Test
    void starterImportRejectsAKeyOwnedByAnotherInstalledStarter() throws IOException {
        InstalledCalendarStarterLookupPort installedStarters = mock(InstalledCalendarStarterLookupPort.class);
        when(installedStarters.organizationsUsingStarter("sail-race-control")).thenReturn(List.of("org-a"));
        when(installedStarters.installedStarterIds("org-a")).thenReturn(List.of("sail-race-control", "other-starter"));
        CalendarDefinition conflict = CalendarDefinition.starterOwned("other-starter", "public-events", Channel.DRAFT);
        when(repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, "other-starter", "public-events", Channel.DRAFT))
                .thenReturn(Optional.of(conflict));
        ImportCalendarDefinitions starterImporter = new ImportCalendarDefinitions(
                repository, noCatalog(), installedStarters, mock(OrganizationGuard.class));

        ImportOutcome outcome = starterImporter.executeStarter("sail-race-control", new ByteArrayInputStream(
                "calendar-definitions:\n  - key: public-events\n    name: Public events\n".getBytes(StandardCharsets.UTF_8)), false);

        assertThat(outcome.errors()).anyMatch(error -> error.contains("other-starter"));
        verify(repository, never()).save(any(CalendarDefinition.class));
    }
}
