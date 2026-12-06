package com.processpuzzle.core.definition;

import com.processpuzzle.core.definition.DefinitionRuleEvaluator.Finding;
import com.processpuzzle.core.definition.DefinitionRuleEvaluator.Level;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class DefinitionRuleProblemsTest {

    @Test
    void mapsEachLevelToAReleaseProblem_andDropsAdvice() {
        DefinitionRuleEvaluator evaluator = (orgKey, context, definition) -> List.of(
                new Finding("a", "broken", null, Level.ERROR),
                new Finding("b", "careful", "rule.b", Level.WARNING),
                new Finding("c", "fyi", null, Level.INFO));

        List<ReleaseProblem> problems = DefinitionRuleProblems.of(evaluator, "demo", "Workflow", "workflow", "w1", Map.of());

        assertThat(problems).extracting(ReleaseProblem::severity, ReleaseProblem::kind, ReleaseProblem::key,
                        ReleaseProblem::errorId, ReleaseProblem::message)
                .containsExactly(
                        tuple(ReleaseProblem.Severity.ERROR, "workflow", "w1", "workflow.release.rule.a", "broken"),
                        tuple(ReleaseProblem.Severity.WARNING, "workflow", "w1", "rule.b", "careful"));
    }

    @Test
    void handsTheRulesTheDefinitionAsPlainJson() {
        AtomicReference<Map<String, Object>> seen = new AtomicReference<>();
        DefinitionRuleEvaluator evaluator = (orgKey, context, definition) -> {
            seen.set(definition);
            return List.of();
        };

        DefinitionRuleProblems.of(evaluator, "demo", "Workflow", "workflow", "w1", new Sample("w1", List.of("a", "b")));

        assertThat(seen.get()).containsEntry("id", "w1").containsEntry("tags", List.of("a", "b"));
    }

    @Test
    void noEvaluatorFindsNothing() {
        assertThat(DefinitionRuleProblems.of(DefinitionRuleEvaluator.NONE, "demo", "Workflow", "workflow", "w1", Map.of())).isEmpty();
    }

    record Sample(String id, List<String> tags) {
    }
}
