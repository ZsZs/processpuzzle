package com.processpuzzle.calendar.definition.usecases.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.usecases.exception.AmbiguousCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionAccessDeniedException;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionNotFoundException;
import com.processpuzzle.calendar.definition.usecases.exception.InvalidCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.exception.StaleCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Authoring and release of the single shared definition catalog owned by each starter. */
@Service
@Transactional
public class StarterCalendarDefinitions {

    private final CalendarDefinitionRepository repository;
    private final CurrentPrincipal principal;
    private final InstalledCalendarStarterLookupPort installedStarters;
    private final EventSubscriptionCheck eventSubscriptions;
    private final OrganizationGuard guard;

    @Autowired
    public StarterCalendarDefinitions(CalendarDefinitionRepository repository, CurrentPrincipal principal,
                                      ObjectProvider<InstalledCalendarStarterLookupPort> installedStarters,
                                      EventSubscriptionCheck eventSubscriptions, OrganizationGuard guard) {
        this(repository, principal, installedStarters.getIfAvailable(() -> orgKey -> List.of()), eventSubscriptions, guard);
    }

    public StarterCalendarDefinitions(CalendarDefinitionRepository repository, CurrentPrincipal principal,
                                      InstalledCalendarStarterLookupPort installedStarters,
                                      EventSubscriptionCheck eventSubscriptions, OrganizationGuard guard) {
        this.repository = repository;
        this.principal = principal;
        this.installedStarters = installedStarters;
        this.eventSubscriptions = eventSubscriptions;
        this.guard = guard;
    }

    public List<CalendarDefinition> findAll(String starterId, Channel channel) {
        requireMaintainer();
        return repository.findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, starterId, channel);
    }

    public CalendarDefinition find(String starterId, String definitionKey, Channel channel) {
        requireMaintainer();
        return repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, channel)
                .orElseThrow(() -> new CalendarDefinitionNotFoundException("starter", starterId, definitionKey));
    }

    public CalendarDefinition save(String starterId, String definitionKey, CalendarDefinition desiredState) {
        requireMaintainer();
        CalendarDefinition definition = repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.DRAFT)
                .map(existing -> replace(existing, desiredState))
                .orElseGet(() -> create(starterId, definitionKey, desiredState));
        validate(starterId, definition);
        CalendarDefinition saved = repository.save(definition);
        for (String orgKey : installedStarters.organizationsUsingStarter(starterId)) {
            guard.declareRoles(orgKey, "starter calendar definition '%s'".formatted(definitionKey), saved.allRoles());
        }
        return saved;
    }

    public void delete(String starterId, String definitionKey) {
        requireMaintainer();
        CalendarDefinition draft = repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.DRAFT)
                .orElseThrow(() -> new CalendarDefinitionNotFoundException("starter", starterId, definitionKey));
        repository.delete(draft);
    }

    public void release(String starterId) {
        requireMaintainer();
        List<CalendarDefinition> drafts = findAllForRelease(starterId, Channel.DRAFT);
        for (CalendarDefinition draft : drafts) {
            validate(starterId, draft);
        }
        ensureNoDuplicateKeys(starterId, drafts);
        List<CalendarDefinition> released = findAllForRelease(starterId, Channel.RELEASED);
        for (CalendarDefinition draft : drafts) {
            CalendarDefinition current = released.stream()
                    .filter(definition -> definition.getDefinitionKey().equals(draft.getDefinitionKey()))
                    .findFirst().orElse(null);
            if (current == null) {
                repository.save(CalendarDefinition.releasedCopyOf(draft));
            } else {
                current.replaceWith(draft);
                repository.save(current);
            }
        }
        repository.deleteAll(released.stream()
                .filter(definition -> drafts.stream().noneMatch(draft ->
                        draft.getDefinitionKey().equals(definition.getDefinitionKey())))
                .toList());
    }

    private List<CalendarDefinition> findAllForRelease(String starterId, Channel channel) {
        return repository.findByOwnerScopeAndOwnerIdAndChannelOrderByDefinitionKeyAsc(
                CalendarDefinitionOwnerScope.STARTER, starterId, channel);
    }

    private void ensureNoDuplicateKeys(String starterId, List<CalendarDefinition> drafts) {
        for (String orgKey : installedStarters.organizationsUsingStarter(starterId)) {
            for (String otherStarterId : installedStarters.installedStarterIds(orgKey)) {
                if (starterId.equals(otherStarterId)) {
                    continue;
                }
                List<CalendarDefinition> otherDefinitions = repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                        CalendarDefinitionOwnerScope.STARTER, otherStarterId);
                for (CalendarDefinition draft : drafts) {
                    if (otherDefinitions.stream().anyMatch(other ->
                            other.getDefinitionKey().equals(draft.getDefinitionKey()))) {
                        throw new AmbiguousCalendarDefinitionException(draft.getDefinitionKey());
                    }
                }
            }
        }
    }

    private static CalendarDefinition replace(CalendarDefinition existing, CalendarDefinition desiredState) {
        if (desiredState.getVersion() != null && !desiredState.getVersion().equals(existing.getVersion())) {
            throw new StaleCalendarDefinitionException(existing.getDefinitionKey());
        }
        existing.replaceWith(desiredState);
        return existing;
    }

    private static CalendarDefinition create(String starterId, String definitionKey, CalendarDefinition desiredState) {
        CalendarDefinition definition = CalendarDefinition.starterOwned(starterId, definitionKey, Channel.DRAFT);
        definition.replaceWith(desiredState);
        definition.setVersion(null);
        return definition;
    }

    private void validate(String starterId, CalendarDefinition definition) {
        List<String> errors = new ArrayList<>(definition.validate());
        if (errors.isEmpty()) {
            for (String orgKey : installedStarters.organizationsUsingStarter(starterId)) {
                errors.addAll(eventSubscriptions.violations(orgKey, definition));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidCalendarDefinitionException(definition.getDefinitionKey(), errors);
        }
    }

    private void requireMaintainer() {
        if (!principal.isPlatformAdmin()) {
            throw new CalendarDefinitionAccessDeniedException();
        }
    }
}