package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlDocument;
import com.processpuzzle.rule.adapter.inbound.dto.RuleYamlEntry;
import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.domain.Severity;
import com.processpuzzle.rule.usecase.service.RuleEngineSync;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Service
public class ImportRules {

    private final RuleDefinitionRepository repository;
    private final RuleEngineSync ruleEngineSync;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    public ImportRules(RuleDefinitionRepository repository, RuleEngineSync ruleEngineSync) {
        this.repository = repository;
        this.ruleEngineSync = ruleEngineSync;
    }

    /**
     * The imported rules are scoped to {@code orgKey} regardless of anything in the file — a YAML
     * entry carries no organization key at all — so an export from one organization can be
     * imported into another.
     */
    @Transactional
    public ImportOutcome execute(String orgKey, InputStream input) throws IOException {
        RuleYamlDocument document = yamlMapper.readValue(input, RuleYamlDocument.class);
        List<RuleYamlEntry> entries = document.rules() == null ? List.of() : document.rules();

        List<String> errors = new ArrayList<>();
        Map<String, RuleYamlEntry> byId = indexById(entries, errors);
        checkExtends(orgKey, byId, errors);
        refuseTakenPlatformIds(orgKey, byId, errors);

        if (!errors.isEmpty()) {
            return new ImportOutcome(0, 0, errors);
        }
        return write(orgKey, byId, errors);
    }

    /** The entries by id; an entry without one, or repeating one, is reported and left out. */
    private static Map<String, RuleYamlEntry> indexById(List<RuleYamlEntry> entries, List<String> errors) {
        Map<String, RuleYamlEntry> byId = new LinkedHashMap<>();
        for (RuleYamlEntry entry : entries) {
            if (entry.id() == null || entry.id().isBlank()) {
                errors.add("A rule entry is missing 'id' and was skipped.");
                continue;
            }
            if (byId.put(entry.id(), entry) != null) {
                errors.add("Duplicate rule id within the import file: '" + entry.id() + "'.");
            }
        }
        return byId;
    }

    /** Each 'extends' must name a rule of the organization or of the file, and must not close a cycle. */
    private void checkExtends(String orgKey, Map<String, RuleYamlEntry> byId, List<String> errors) {
        // Only this organization's existing rules can satisfy an 'extends' reference.
        Map<String, String> extendsLinks = new HashMap<>();
        for (RuleDefinition existing : repository.findByOrgKeyAndChannel(orgKey, Channel.DRAFT)) {
            extendsLinks.put(existing.getId(), existing.getExtendsRuleId());
        }
        for (RuleYamlEntry entry : byId.values()) {
            extendsLinks.put(entry.id(), entry.extendsRuleId());
        }

        for (RuleYamlEntry entry : byId.values()) {
            String parentId = entry.extendsRuleId();
            if (parentId == null) {
                continue;
            }
            if (!extendsLinks.containsKey(parentId)) {
                errors.add("Rule '" + entry.id() + "' extends unknown rule '" + parentId + "'.");
                continue;
            }
            if (createsCycle(entry.id(), extendsLinks)) {
                errors.add("Rule '" + entry.id() + "' is part of an extends cycle.");
            }
        }
    }

    /** A tenant may not import a rule under an id the platform's rules hold: evaluation would ignore it. */
    private void refuseTakenPlatformIds(String orgKey, Map<String, RuleYamlEntry> byId, List<String> errors) {
        if (PlatformRules.isPlatform(orgKey)) {
            return;
        }
        for (RuleYamlEntry entry : byId.values()) {
            if (!repository.existsByOrgKeyAndIdAndChannel(orgKey, entry.id(), Channel.DRAFT)
                    && repository.existsByOrgKeyAndIdAndChannel(PlatformRules.ORG_KEY, entry.id(), Channel.DRAFT)) {
                errors.add("Rule '" + entry.id() + "' already exists.");
            }
        }
    }

    /** Creates or updates each entry as a draft, and reports what was written. */
    private ImportOutcome write(String orgKey, Map<String, RuleYamlEntry> byId, List<String> errors) {
        int created = 0;
        int updated = 0;
        List<String> written = new ArrayList<>();
        for (RuleYamlEntry entry : byId.values()) {
            written.add(entry.id());
            Optional<RuleDefinition> existing = repository.findByOrgKeyAndIdAndChannel(orgKey, entry.id(), Channel.DRAFT);
            if (existing.isPresent()) {
                applyEntry(existing.get(), entry);
                repository.save(existing.get());
                updated++;
            } else {
                repository.save(newRule(orgKey, entry));
                created++;
            }
        }
        return new ImportOutcome(created, updated, errors, written);
    }

    private RuleDefinition newRule(String orgKey, RuleYamlEntry entry) {
        return new RuleDefinition(
                orgKey, entry.id(), entry.name(), entry.description(), entry.context(),
                entry.expression(), parseSeverity(entry.severity()),
                entry.message(), entry.translocoId(), entry.extendsRuleId(),
                Boolean.TRUE.equals(entry.override()),
                entry.enabled() == null || entry.enabled(),
                entry.fields());
    }

    /**
     * Deletes every rule of {@code orgKey}, for a Business Starter install that replaces them. The
     * engine forgets them after commit only, so a dry run leaves it as it was; a rule the starter
     * re-creates is registered again after that, in the order the synchronizations were added.
     *
     * @return the ids deleted
     */
    @Transactional
    public List<String> removeAll(String orgKey) {
        List<RuleDefinition> rules = repository.findByOrgKey(orgKey);
        repository.deleteAll(rules);
        // Flushed now: Hibernate orders inserts before deletes, so a rule the starter re-creates
        // under the same id would otherwise collide with its own not-yet-deleted row.
        repository.flush();
        // Each rule has a draft and a released row; it is one rule, and the engine knows it once.
        List<String> ids = rules.stream().map(RuleDefinition::getId).distinct().toList();
        ids.forEach(id -> ruleEngineSync.unregisterAfterCommit(orgKey, id));
        return ids;
    }

    private void applyEntry(RuleDefinition rule, RuleYamlEntry entry) {
        rule.setName(entry.name());
        rule.setDescription(entry.description());
        rule.setContext(entry.context());
        rule.setExpression(entry.expression());
        rule.setSeverity(parseSeverity(entry.severity()));
        rule.setMessage(entry.message());
        rule.setTranslocoId(entry.translocoId());
        rule.setExtendsRuleId(entry.extendsRuleId());
        rule.setOverride(Boolean.TRUE.equals(entry.override()));
        rule.setEnabled(entry.enabled() == null || entry.enabled());
        rule.setFields(entry.fields());
    }

    private Severity parseSeverity(String value) {
        if (value == null || value.isBlank()) {
            return Severity.ERROR;
        }
        return Severity.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    private boolean createsCycle(String startId, Map<String, String> extendsLinks) {
        Set<String> visited = new HashSet<>();
        String cursor = extendsLinks.get(startId);
        while (cursor != null) {
            if (cursor.equals(startId) || !visited.add(cursor)) {
                return true;
            }
            cursor = extendsLinks.get(cursor);
        }
        return false;
    }
}
