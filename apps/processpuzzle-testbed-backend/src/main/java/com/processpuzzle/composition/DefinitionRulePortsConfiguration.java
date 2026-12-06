package com.processpuzzle.composition;

import com.processpuzzle.core.definition.DefinitionRuleEvaluator;
import com.processpuzzle.rule.usecase.EvaluateObject;
import com.processpuzzle.rule.usecase.EvaluationOutcome;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Answers {@link DefinitionRuleEvaluator} — what base-workflow and base-state ask before releasing a definition —
 * from base-rule. Like {@link BaseAppPortsConfiguration}, this is where the knowledge that both are deployed together
 * lives, so neither feature library names base-rule for this.
 *
 * <p>{@code EvaluateObject} applies the organization's own rules and the platform's, so a platform convention reaches
 * every tenant's release without the tenant authoring or seeing it.
 */
@Configuration
public class DefinitionRulePortsConfiguration {

    @Bean
    public DefinitionRuleEvaluator definitionRuleEvaluator(EvaluateObject evaluateObject) {
        return (orgKey, context, definition) -> findings(evaluateObject.execute(orgKey, context, definition));
    }

    private static List<DefinitionRuleEvaluator.Finding> findings(EvaluationOutcome outcome) {
        if (outcome == null || outcome.violations() == null) {
            return List.of();
        }
        return outcome.violations().stream()
                .map(violation -> new DefinitionRuleEvaluator.Finding(violation.ruleId(), violation.message(),
                        violation.translocoId(),
                        violation.severity() == null
                                ? DefinitionRuleEvaluator.Level.ERROR
                                : DefinitionRuleEvaluator.Level.valueOf(violation.severity().name())))
                .toList();
    }
}
