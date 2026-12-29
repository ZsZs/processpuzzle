package com.processpuzzle.calendar.definition.usecases.inbound;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionRepository;
import com.processpuzzle.calendar.definition.domain.CalendarDefinitionOwnerScope;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.CalendarVisibility;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.PublicDetail;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.calendar.definition.usecases.outbound.InstalledCalendarStarterLookupPort;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Upserting, all-or-nothing bulk import of a {@code calendar-definitions:} YAML list, for the seed files a host
 * application ships. Existing drafts are replaced rather than rejected, so an edited seed file reaches a
 * stack that has already been seeded. If any entry is invalid nothing is persisted and every problem is
 * reported. A seeded set is a vetted one the running application is meant to have, so with
 * {@code release} the imported definitions also become the released rows — and nothing a designer drafted
 * besides.
 */
@Service
public class ImportCalendarDefinitions {

    private final CalendarDefinitionRepository repository;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final EventSubscriptionCheck eventSubscriptions;
    private final InstalledCalendarStarterLookupPort installedStarters;
    private final OrganizationGuard guard;

    public ImportCalendarDefinitions(CalendarDefinitionRepository repository, EventSubscriptionCheck eventSubscriptions) {
        this(repository, eventSubscriptions, orgKey -> List.of(), null);
    }

    @Autowired
    public ImportCalendarDefinitions(CalendarDefinitionRepository repository, EventSubscriptionCheck eventSubscriptions,
                                     ObjectProvider<InstalledCalendarStarterLookupPort> installedStarters,
                                     OrganizationGuard guard) {
        this(repository, eventSubscriptions, installedStarters.getIfAvailable(() -> orgKey -> List.of()), guard);
    }

    public ImportCalendarDefinitions(CalendarDefinitionRepository repository, EventSubscriptionCheck eventSubscriptions,
                                     InstalledCalendarStarterLookupPort installedStarters, OrganizationGuard guard) {
        this.repository = repository;
        this.eventSubscriptions = eventSubscriptions;
        this.installedStarters = installedStarters;
        this.guard = guard;
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportOutcome execute(String orgKey, InputStream input, boolean release) throws IOException {
        Map<String, CalendarDefinition> byKey = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (Entry entry : parse(input)) {
            CalendarDefinition definition = entry.toDomain(orgKey);
            List<String> violations = new ArrayList<>(definition.validate());
            if (violations.isEmpty()) {
                violations.addAll(eventSubscriptions.violations(orgKey, definition));
            }
            if (!violations.isEmpty()) {
                errors.add("'%s': %s".formatted(definition.getDefinitionKey(), String.join("; ", violations)));
            } else if (byKey.put(definition.getDefinitionKey(), definition) != null) {
                errors.add("Duplicate key within the import file: '%s'".formatted(definition.getDefinitionKey()));
            }
        }
        if (!errors.isEmpty()) {
            return ImportOutcome.rejected(errors);
        }

        int created = 0;
        int updated = 0;
        List<String> updatedKeys = new ArrayList<>();
        for (CalendarDefinition definition : byKey.values()) {
            if (write(orgKey, definition, Channel.DRAFT)) {
                updated++;
                updatedKeys.add(definition.getDefinitionKey());
            } else {
                created++;
            }
            if (release) {
                write(orgKey, definition, Channel.RELEASED);
            }
        }
        return new ImportOutcome(created, updated, List.of(), List.copyOf(byKey.keySet()), List.copyOf(updatedKeys));
    }

    /** Imports the vetted starter bundle's calendar content into its single shared catalog. */
    @Transactional(rollbackFor = Exception.class)
    public ImportOutcome executeStarter(String starterId, InputStream input, boolean release) throws IOException {
        List<String> orgs = installedStarters.organizationsUsingStarter(starterId);
        StarterImport imported = readStarterDefinitions(starterId, input, orgs);
        if (!imported.errors().isEmpty()) {
            return ImportOutcome.rejected(imported.errors());
        }
        declareStarterRoles(orgs, imported.definitions());
        return writeStarterDefinitions(starterId, imported.definitions(), release);
    }

    private StarterImport readStarterDefinitions(String starterId, InputStream input, List<String> orgs) throws IOException {
        Map<String, CalendarDefinition> byKey = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (Entry entry : parse(input)) {
            CalendarDefinition definition = entry.toStarterDomain(starterId);
            List<String> violations = validateStarterDefinition(starterId, definition, orgs);
            if (!violations.isEmpty()) {
                errors.add("'%s': %s".formatted(definition.getDefinitionKey(), String.join("; ", violations)));
            } else if (byKey.put(definition.getDefinitionKey(), definition) != null) {
                errors.add("Duplicate key within the import file: '%s'".formatted(definition.getDefinitionKey()));
            }
        }
        return new StarterImport(byKey, errors);
    }

    private List<String> validateStarterDefinition(String starterId, CalendarDefinition definition, List<String> orgs) {
        List<String> violations = new ArrayList<>(definition.validate());
        if (violations.isEmpty()) {
            for (String orgKey : orgs) {
                validateStarterDefinitionForOrganization(starterId, definition, orgKey, violations);
            }
        }
        return violations;
    }

    private void validateStarterDefinitionForOrganization(String starterId, CalendarDefinition definition, String orgKey,
                                                          List<String> violations) {
        violations.addAll(eventSubscriptions.violations(orgKey, definition));
        for (String otherStarter : installedStarters.installedStarterIds(orgKey)) {
            if (!starterId.equals(otherStarter) && starterCatalogHasKey(otherStarter, definition.getDefinitionKey())) {
                violations.add("calendar key is also owned by installed starter '" + otherStarter + "'");
            }
        }
    }

    private boolean starterCatalogHasKey(String starterId, String definitionKey) {
        return repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.DRAFT).isPresent()
                || repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                        CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, Channel.RELEASED).isPresent();
    }

    private void declareStarterRoles(List<String> orgs, Map<String, CalendarDefinition> definitions) {
        if (guard == null) {
            return;
        }
        for (String orgKey : orgs) {
            for (CalendarDefinition definition : definitions.values()) {
                guard.declareRoles(orgKey, "starter calendar definition '%s'".formatted(definition.getDefinitionKey()),
                        definition.allRoles());
            }
        }
    }

    private ImportOutcome writeStarterDefinitions(String starterId, Map<String, CalendarDefinition> definitions,
                                                  boolean release) {
        int created = 0;
        int updated = 0;
        List<String> updatedKeys = new ArrayList<>();
        for (CalendarDefinition definition : definitions.values()) {
            if (writeStarter(starterId, definition, Channel.DRAFT)) {
                updated++;
                updatedKeys.add(definition.getDefinitionKey());
            } else {
                created++;
            }
            if (release) {
                writeStarter(starterId, definition, Channel.RELEASED);
            }
        }
        return new ImportOutcome(created, updated, List.of(), List.copyOf(definitions.keySet()), List.copyOf(updatedKeys));
    }

    private record StarterImport(Map<String, CalendarDefinition> definitions, List<String> errors) {
    }

    /**
     * Deletes every draft of the organization, for a starter that replaces what is there. The released rows go with
     * the next release, which removes the released rows that have no draft.
     *
     * @return the keys removed
     */
    @Transactional
    public List<String> removeAll(String orgKey) {
        List<CalendarDefinition> drafts = repository.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, Channel.DRAFT);
        repository.deleteAll(drafts);
        return drafts.stream().map(CalendarDefinition::getDefinitionKey).toList();
    }

    /** @return whether the row existed and was replaced */
    private boolean write(String orgKey, CalendarDefinition definition, Channel channel) {
        Optional<CalendarDefinition> existing =
                repository.findByOrgKeyAndDefinitionKeyAndChannel(orgKey, definition.getDefinitionKey(), channel);
        if (existing.isPresent()) {
            existing.get().replaceWith(definition);
            repository.save(existing.get());
            return true;
        }
        CalendarDefinition row = CalendarDefinition.releasedCopyOf(definition);
        row.setChannel(channel);
        repository.save(row);
        return false;
    }

    private boolean writeStarter(String starterId, CalendarDefinition definition, Channel channel) {
        Optional<CalendarDefinition> existing = repository.findByOwnerScopeAndOwnerIdAndDefinitionKeyAndChannel(
                CalendarDefinitionOwnerScope.STARTER, starterId, definition.getDefinitionKey(), channel);
        if (existing.isPresent()) {
            existing.get().replaceWith(definition);
            repository.save(existing.get());
            return true;
        }
        CalendarDefinition row = channel == Channel.RELEASED
                ? CalendarDefinition.releasedCopyOf(definition)
                : CalendarDefinition.starterOwned(starterId, definition.getDefinitionKey(), Channel.DRAFT);
        if (channel == Channel.DRAFT) {
            row.replaceWith(definition);
        }
        repository.save(row);
        return false;
    }

    private List<Entry> parse(InputStream input) throws IOException {
        try {
            Document document = yamlMapper.readValue(input, Document.class);
            return document == null || document.calendarDefinitions() == null ? List.of() : document.calendarDefinitions();
        } catch (MismatchedInputException e) {
            // An empty file.
            return List.of();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Document(@JsonProperty("calendar-definitions") List<Entry> calendarDefinitions) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Entry(String key, String name, String description, CalendarKind kind, CalendarVisibility visibility,
                 List<String> readRoles, List<String> bookRoles, List<String> manageRoles, PublicDetail publicDetail,
                 List<EntryKind> allowedKinds, Integer capacity, Integer slotMinutes, Integer minDurationMinutes,
                 Integer maxDurationMinutes, Integer horizonDays, List<EventSubscription> eventSubscriptions) {

        CalendarDefinition toDomain(String orgKey) {
            return CalendarDefinition.builder()
                    .orgKey(orgKey)
                    .definitionKey(key)
                    .name(name)
                    .description(description)
                    .kind(kind == null ? CalendarKind.TEAM : kind)
                    .visibility(visibility == null ? CalendarVisibility.AUTHENTICATED : visibility)
                    .readRoles(copy(readRoles))
                    .bookRoles(copy(bookRoles))
                    .manageRoles(copy(manageRoles))
                    .publicDetail(publicDetail == null ? PublicDetail.BUSY_ONLY : publicDetail)
                    .allowedKinds(copy(allowedKinds))
                    .capacity(capacity == null ? 1 : capacity)
                    .slotMinutes(slotMinutes)
                    .minDurationMinutes(minDurationMinutes)
                    .maxDurationMinutes(maxDurationMinutes)
                    .horizonDays(horizonDays)
                    .eventSubscriptions(copy(eventSubscriptions))
                    .build();
        }

        CalendarDefinition toStarterDomain(String starterId) {
            CalendarDefinition definition = CalendarDefinition.starterOwned(starterId, key, Channel.DRAFT);
            definition.replaceWith(toDomain(starterId));
            return definition;
        }

        private static <T> List<T> copy(List<T> values) {
            return values == null ? new ArrayList<>() : new ArrayList<>(values);
        }
    }
}
