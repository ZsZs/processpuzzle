package com.processpuzzle.core.definition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

/**
 * What a feature does with {@link DefinitionRuleEvaluator}: hands it a definition and reads the answer as release
 * problems. A rule's own severity decides — an ERROR refuses the release, a WARNING lets it through once confirmed, and
 * an INFO is advice that is not worth a confirmation, so it is not reported.
 *
 * <p>Rules are applied at release, not at save: a draft may be unfinished, and the designer is told of a rule while
 * editing by the form itself. Only what would go live is refused.
 */
public final class DefinitionRuleProblems {

    private static final TypeReference<Map<String, Object>> AS_MAP = new TypeReference<>() { };

    /** Dates as ISO strings, as the REST response shows them, so a rule sees what the designer's form holds. */
    private static final ObjectMapper JSON = JsonMapper.builder()
            .findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private DefinitionRuleProblems() {
    }

    /**
     * The problems the rules of {@code context} find in {@code definition}.
     *
     * @param kind       the definition's kind, one of {@link DefinitionKinds}
     * @param key        the definition's key
     * @param model      the definition as the REST API shows it; converted to plain JSON for the rules
     */
    public static List<ReleaseProblem> of(DefinitionRuleEvaluator evaluator, String orgKey, String context,
                                          String kind, String key, Object model) {
        return evaluator.evaluate(orgKey, context, JSON.convertValue(model, AS_MAP)).stream()
                .filter(finding -> finding.level() != DefinitionRuleEvaluator.Level.INFO)
                .map(finding -> problem(kind, key, finding))
                .toList();
    }

    private static ReleaseProblem problem(String kind, String key, DefinitionRuleEvaluator.Finding finding) {
        String errorId = finding.translocoId() == null || finding.translocoId().isBlank()
                ? kind + ".release.rule." + finding.ruleId()
                : finding.translocoId();
        return finding.level() == DefinitionRuleEvaluator.Level.ERROR
                ? ReleaseProblem.error(kind, key, errorId, finding.message())
                : ReleaseProblem.warning(kind, key, errorId, finding.message());
    }
}
