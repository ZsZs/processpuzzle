package com.processpuzzle.calendar.definition.usecases.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.usecases.exception.AmbiguousCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionNotFoundException;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FindCalendarDefinition {

    private final CalendarDefinitionRepository repository;
    private final OrganizationGuard guard;
    private final InstalledCalendarStarterLookupPort installedStarters;

    @Autowired
    public FindCalendarDefinition(CalendarDefinitionRepository repository, OrganizationGuard guard,
                                  ObjectProvider<InstalledCalendarStarterLookupPort> installedStarters) {
        this(repository, guard, installedStarters.getIfAvailable(() -> orgKey -> List.of()));
    }

    public FindCalendarDefinition(CalendarDefinitionRepository repository, OrganizationGuard guard,
                                  InstalledCalendarStarterLookupPort installedStarters) {
        this.repository = repository;
        this.guard = guard;
        this.installedStarters = installedStarters;
    }

    /**
     * A designer's question, about the draft or the released row. Reading the draft is designing, so it
     * needs the design right; the released row only membership.
     */
    public CalendarDefinition find(String orgKey, String definitionKey, Channel channel) {
        requireRead(orgKey, channel);
        return resolve(orgKey, definitionKey, channel)
                .orElseThrow(() -> new CalendarDefinitionNotFoundException(orgKey, definitionKey));
    }

    public List<CalendarDefinition> findAll(String orgKey, Channel channel) {
        requireRead(orgKey, channel);
        return resolveAll(orgKey, channel);
    }

    /** The trusted event-subscription workflow reads the released catalog without a caller session. */
    public List<CalendarDefinition> findReleasedForEventSubscriptions(String orgKey) {
        return resolveAll(orgKey, Channel.RELEASED);
    }

    private List<CalendarDefinition> resolveAll(String orgKey, Channel channel) {
        Map<String, CalendarDefinition> resolved = new TreeMap<>();
        Map<String, String> starterOwnerByKey = new HashMap<>();
        Set<String> starterOwnedKeys = new HashSet<>();
        for (String starterId : installedStarters.installedStarterIds(orgKey)) {
            for (CalendarDefinition definition : repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                    CalendarDefinitionOwnerScope.STARTER, starterId)) {
                String previousOwner = starterOwnerByKey.putIfAbsent(definition.getDefinitionKey(), starterId);
                if (previousOwner != null && !previousOwner.equals(starterId)) {
                    throw new AmbiguousCalendarDefinitionException(definition.getDefinitionKey());
                }
                starterOwnedKeys.add(definition.getDefinitionKey());
                if (definition.getChannel() == channel) {
                    resolved.put(definition.getDefinitionKey(), definition);
                }
            }
        }
        for (CalendarDefinition definition : repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, channel)) {
            if (!starterOwnedKeys.contains(definition.getDefinitionKey())) {
                resolved.putIfAbsent(definition.getDefinitionKey(), definition);
            }
        }
        return List.copyOf(resolved.values());
    }

    /**
     * The released definition, or empty when the organization released none of that key: what the running
     * application reads. For callers that already checked the caller's membership.
     */
    public Optional<CalendarDefinition> released(String orgKey, String definitionKey) {
        return definitionKey == null
                ? Optional.empty()
                : resolve(orgKey, definitionKey, Channel.RELEASED);
    }

    /**
     * Locks the released row of a calendar until the transaction ends, for a booking that must count the bookings already
     * in place. Callers must already have decided that the caller may book.
     */
    public void lockReleased(String orgKey, String definitionKey) {
        released(orgKey, definitionKey).ifPresent(definition ->
                repository.lockReleased(definition.getOwnerScope(), definition.getOwnerId(), definitionKey));
    }

    /** Whether an installed starter already owns this key, even if an organization has a legacy shadow copy. */
    public boolean starterOwnsKey(String orgKey, String definitionKey) {
        return installedStarters.installedStarterIds(orgKey).stream().anyMatch(starterId ->
                repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.DRAFT).isPresent()
                        || repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.RELEASED).isPresent());
    }

    private Optional<CalendarDefinition> resolve(String orgKey, String definitionKey, Channel channel) {
        List<CalendarDefinition> starterOwners = new ArrayList<>();
        for (String starterId : installedStarters.installedStarterIds(orgKey)) {
            starterOwners.addAll(repository.findByOwnerScopeAndOwnerIdOrderByDefinitionKeyAsc(
                            CalendarDefinitionOwnerScope.STARTER, starterId).stream()
                    .filter(definition -> definition.getDefinitionKey().equals(definitionKey))
                    .toList());
        }
        Set<String> owners = starterOwners.stream().map(CalendarDefinition::getOwnerId).collect(Collectors.toSet());
        if (owners.size() > 1) {
            throw new AmbiguousCalendarDefinitionException(definitionKey);
        }
        if (!owners.isEmpty()) {
            return starterOwners.stream().filter(definition -> definition.getChannel() == channel).findFirst();
        }
        return repository.findByOrgKeyAndDefinitionKeyAndChannel(orgKey, definitionKey, channel);
    }

    private void requireRead(String orgKey, Channel channel) {
        if (channel == Channel.DRAFT) {
            guard.requireDesign(orgKey);
        } else {
            guard.requireAccess(orgKey);
        }
    }
}
