package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.domain.Severity;
import com.processpuzzle.rule.usecase.engine.RuleEngine;
import com.processpuzzle.rule.usecase.engine.RuleKey;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class EvaluateObject {

    private final RuleDefinitionRepository repository;
    private final RuleEngine ruleEngine;

    public EvaluateObject(RuleDefinitionRepository repository, RuleEngine ruleEngine) {
        this.repository = repository;
        this.ruleEngine = ruleEngine;
    }

    /**
     * Applies {@code orgKey}'s own rules and the platform's ({@link PlatformRules}); another organization's are never
     * evaluated. A platform rule and a tenant rule of the same id are one rule — the platform's — so a tenant cannot
     * shadow a platform rule by reusing its id.
     */
    public EvaluationOutcome execute(String orgKey, String context, Map<String, Object> entity) {
        if (context == null || context.isBlank()) {
            throw new IllegalArgumentException("context is required");
        }
        if (entity == null) {
            throw new IllegalArgumentException("entity is required");
        }

        List<RuleViolation> violations = new ArrayList<>();
        for (RuleDefinition rule : applicableRules(orgKey, context)) {
            if (!rule.isEnabled()) {
                continue;
            }
            RuleKey key = RuleKey.of(rule.getOrgKey(), rule.getId());
            try {
                // Units and rates are the checked organization's, whoever owns the rule.
                if (!ruleEngine.evaluate(key, rule.getExpression(), entity, orgKey)) {
                    violations.add(new RuleViolation(
                            rule.getId(), rule.getName(), rule.getSeverity(),
                            messageFor(rule), rule.getTranslocoId()));
                }
            } catch (RuntimeException ex) {
                violations.add(new RuleViolation(
                        rule.getId(), rule.getName(), Severity.ERROR,
                        "Evaluation failed: " + ex.getMessage(), rule.getTranslocoId()));
            }
        }

        boolean passed = violations.stream().noneMatch(v -> v.severity() == Severity.ERROR);
        return new EvaluationOutcome(passed, violations);
    }

    private List<RuleDefinition> applicableRules(String orgKey, String context) {
        List<RuleDefinition> own = repository.findByOrgKeyAndContextAndChannel(orgKey, context, Channel.RELEASED);
        if (PlatformRules.isPlatform(orgKey)) {
            return own;
        }
        List<RuleDefinition> platform = repository.findByOrgKeyAndContextAndChannel(PlatformRules.ORG_KEY, context, Channel.RELEASED);
        if (platform.isEmpty()) {
            return own;
        }
        Set<String> platformIds = platform.stream().map(RuleDefinition::getId).collect(Collectors.toSet());
        List<RuleDefinition> applicable = new ArrayList<>(platform);
        own.stream().filter(rule -> !platformIds.contains(rule.getId())).forEach(applicable::add);
        return applicable;
    }

    private static String messageFor(RuleDefinition rule) {
        if (rule.getMessage() != null && !rule.getMessage().isBlank()) {
            return rule.getMessage();
        }
        if (rule.getDescription() != null && !rule.getDescription().isBlank()) {
            return rule.getDescription();
        }
        return rule.getName();
    }
}
