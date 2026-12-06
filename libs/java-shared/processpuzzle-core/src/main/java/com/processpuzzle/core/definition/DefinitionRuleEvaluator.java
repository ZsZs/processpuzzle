package com.processpuzzle.core.definition;

import java.util.List;
import java.util.Map;

/**
 * Outbound port that judges a definition a designer authored — a workflow, a state machine — against the rules for its
 * kind: the platform's own and the organization's. What makes those conventions configuration rather than code; see
 * {@code docs/platform-rules-plan.md}.
 *
 * <p>Stated here, in the open core, so that each feature library asks the same question the same way without compiling
 * against base-rule: the deploying application answers it with an adapter over the rule engine. Unanswered, it finds
 * nothing, and a host without a rule engine releases as it always did. {@code base-app} keeps its own port of the same
 * shape for historical reasons.
 */
@FunctionalInterface
public interface DefinitionRuleEvaluator {

    /** Finds nothing: what a host without a rule engine gets. */
    DefinitionRuleEvaluator NONE = (orgKey, context, definition) -> List.of();

    /**
     * @param orgKey     whose rules apply, besides the platform's
     * @param context    the rule context, the {@code entityName} of the designer's descriptor
     * @param definition the definition as plain JSON, exactly the shape the designer's form holds
     * @return one finding per broken rule
     */
    List<Finding> evaluate(String orgKey, String context, Map<String, Object> definition);

    /** How seriously a broken rule is to be taken. */
    enum Level { ERROR, WARNING, INFO }

    /**
     * One broken rule.
     *
     * @param ruleId      the rule's id
     * @param message     explanation in the platform's default language
     * @param translocoId the rule author's own translation key, or {@code null}
     * @param level       the rule's severity
     */
    record Finding(String ruleId, String message, String translocoId, Level level) {
    }
}
