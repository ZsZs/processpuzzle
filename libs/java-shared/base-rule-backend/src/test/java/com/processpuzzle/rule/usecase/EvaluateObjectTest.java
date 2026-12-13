package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.rule.domain.PlatformRules;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
import com.processpuzzle.rule.domain.Severity;
import com.processpuzzle.rule.usecase.engine.RuleEngine;
import com.processpuzzle.rule.usecase.engine.RuleKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Complements {@link RuleTenantIsolationTest}, which drives the same use case against GraalJS. */
class EvaluateObjectTest {

    private static final Map<String, Object> ENTITY = Map.of("quantity", 3);
    private static final RuleKey KEY = RuleKey.of("demo", "max-quantity");

    private RuleDefinitionRepository repository;
    private RuleEngine ruleEngine;
    private EvaluateObject evaluateObject;

    @BeforeEach
    void setUp() {
        repository = mock(RuleDefinitionRepository.class);
        ruleEngine = mock(RuleEngine.class);
        evaluateObject = new EvaluateObject(repository, ruleEngine);
    }

    @Test
    void rejectsAMissingContextBeforeTouchingTheDatabase() {
        assertThatThrownBy(() -> evaluateObject.execute("demo", null, ENTITY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("context is required");
        assertThatThrownBy(() -> evaluateObject.execute("demo", "  ", ENTITY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("context is required");

        verifyNoInteractions(repository, ruleEngine);
    }

    @Test
    void rejectsAMissingEntity() {
        assertThatThrownBy(() -> evaluateObject.execute("demo", "Order", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("entity is required");

        verifyNoInteractions(repository, ruleEngine);
    }

    @Test
    void passesWhenNoRuleIsDefinedForTheContext() {
        when(repository.findByOrgKeyAndContextAndChannel("demo", "Order", Channel.RELEASED)).thenReturn(List.of());

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.violations()).isEmpty();
    }

    @Test
    void evaluatesThePersistedExpressionWithoutPublishingARegistration() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", null, true));
        when(ruleEngine.evaluate(eq(KEY), eq("entity.quantity <= 5"), any(), eq("demo"))).thenReturn(true);

        evaluateObject.execute("demo", "Order", ENTITY);

        verify(ruleEngine).evaluate(KEY, "entity.quantity <= 5", ENTITY, "demo");
        verify(ruleEngine, never()).registerRule(any(RuleKey.class), anyString());
    }

    @Test
    void aChangedDatabaseExpressionIsForwardedEvenWhenTheKeyIsUnchanged() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", null, true));
        evaluateObject.execute("demo", "Order", ENTITY);
        RuleDefinition edited = rule("max-quantity", Severity.ERROR, "too many", null, true);
        edited.setExpression("false");
        stubRules(edited);
        evaluateObject.execute("demo", "Order", ENTITY);

        verify(ruleEngine).evaluate(KEY, "entity.quantity <= 5", ENTITY, "demo");
        verify(ruleEngine).evaluate(KEY, "false", ENTITY, "demo");
        verify(ruleEngine, never()).registerRule(any(RuleKey.class), anyString());
    }

    @Test
    void skipsDisabledRulesEntirely() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", null, false));

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.passed()).isTrue();
        verifyNoInteractions(ruleEngine);
    }

    @Test
    void aFailingErrorRuleFailsTheWholeEvaluation() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", "rule.max", true));
        when(ruleEngine.evaluate(eq(KEY), anyString(), any(), eq("demo"))).thenReturn(false);

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.violations()).singleElement().satisfies(violation -> {
            assertThat(violation.ruleId()).isEqualTo("max-quantity");
            assertThat(violation.ruleName()).isEqualTo("max-quantity");
            assertThat(violation.severity()).isEqualTo(Severity.ERROR);
            assertThat(violation.message()).isEqualTo("too many");
            assertThat(violation.translocoId()).isEqualTo("rule.max");
        });
    }

    @Test
    void aFailingWarningIsReportedWithoutFailingTheEvaluation() {
        stubRules(rule("max-quantity", Severity.WARNING, "consider fewer", null, true));
        when(ruleEngine.evaluate(eq(KEY), anyString(), any(), eq("demo"))).thenReturn(false);

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.passed()).isTrue();
        assertThat(outcome.violations()).extracting(RuleViolation::severity).containsExactly(Severity.WARNING);
    }

    @Test
    void aBrokenExpressionBecomesAnErrorViolationInsteadOfPropagating() {
        stubRules(rule("max-quantity", Severity.WARNING, "consider fewer", null, true));
        when(ruleEngine.evaluate(eq(KEY), anyString(), any(), eq("demo"))).thenThrow(new IllegalStateException("not a boolean"));

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        // Escalated to ERROR even though the rule itself is a WARNING: a rule that cannot be
        // evaluated must not silently pass.
        assertThat(outcome.passed()).isFalse();
        assertThat(outcome.violations()).singleElement().satisfies(violation -> {
            assertThat(violation.severity()).isEqualTo(Severity.ERROR);
            assertThat(violation.message()).isEqualTo("Evaluation failed: not a boolean");
        });
    }

    @Test
    void fallsBackFromMessageToDescriptionToName() {
        RuleDefinition blankMessage = rule("max-quantity", Severity.ERROR, "  ", null, true);
        blankMessage.setDescription("described");
        stubRules(blankMessage);
        when(ruleEngine.evaluate(eq(KEY), anyString(), any(), eq("demo"))).thenReturn(false);

        assertThat(evaluateObject.execute("demo", "Order", ENTITY).violations())
                .extracting(RuleViolation::message).containsExactly("described");

        RuleDefinition blankDescription = rule("max-quantity", Severity.ERROR, null, null, true);
        blankDescription.setDescription("   ");
        stubRules(blankDescription);

        assertThat(evaluateObject.execute("demo", "Order", ENTITY).violations())
                .extracting(RuleViolation::message).containsExactly("max-quantity");

        stubRules(rule("max-quantity", Severity.ERROR, null, null, true));

        assertThat(evaluateObject.execute("demo", "Order", ENTITY).violations())
                .extracting(RuleViolation::message).containsExactly("max-quantity");
    }

    @Test
    void evaluatesThePlatformsRulesAlongsideTheTenantsOwn() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", null, true));
        stubPlatformRules(platformRule("id-is-lowercase", Severity.WARNING));
        when(ruleEngine.evaluate(any(), anyString(), any(), anyString())).thenReturn(false);

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.violations()).extracting(RuleViolation::ruleId)
                .containsExactly("id-is-lowercase", "max-quantity");
        // The platform rule keeps its own key, but is judged with the tenant's units.
        verify(ruleEngine).evaluate(RuleKey.of(PlatformRules.ORG_KEY, "id-is-lowercase"), "entity.quantity <= 5", ENTITY, "demo");
    }

    @Test
    void evaluatesTheCommonsRulesAlongsideTheTenantsOwn() {
        stubRules(rule("max-quantity", Severity.ERROR, "too many", null, true));
        RuleDefinition commonRule = new RuleDefinition("sailrc-common", "race-deadline-before-from", "Deadline before start", null,
                "Order", "false", Severity.ERROR, "Deadline must be before start", null, null, false, true, List.of());
        when(repository.findByOrgKeyAndContextAndChannel("sailrc-common", "Order", Channel.RELEASED)).thenReturn(List.of(commonRule));
        DataSpaceDirectory directory = mock(DataSpaceDirectory.class);
        when(directory.commonsOf("demo")).thenReturn(Set.of("sailrc-common"));
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSpaceDirectory> dataSpaces = mock(ObjectProvider.class);
        when(dataSpaces.getIfAvailable()).thenReturn(directory);
        when(ruleEngine.evaluate(any(), anyString(), any(), eq("demo"))).thenReturn(false);
        EvaluateObject evaluator = new EvaluateObject(repository, ruleEngine, dataSpaces);

        EvaluationOutcome outcome = evaluator.execute("demo", "Order", ENTITY);

        assertThat(outcome.violations()).extracting(RuleViolation::ruleId)
                .containsExactly("race-deadline-before-from", "max-quantity");
        verify(ruleEngine).evaluate(RuleKey.of("sailrc-common", "race-deadline-before-from"), "false", ENTITY, "demo");
    }

    @Test
    void aTenantRuleCannotShadowAPlatformRuleOfTheSameId() {
        stubRules(rule("id-is-lowercase", Severity.WARNING, "tenant's own", null, false));
        stubPlatformRules(platformRule("id-is-lowercase", Severity.ERROR));
        when(ruleEngine.evaluate(any(), anyString(), any(), anyString())).thenReturn(false);

        EvaluationOutcome outcome = evaluateObject.execute("demo", "Order", ENTITY);

        assertThat(outcome.violations()).hasSize(1);
        assertThat(outcome.violations().get(0).severity()).isEqualTo(Severity.ERROR);
        verify(ruleEngine, never()).evaluate(eq(RuleKey.of("demo", "id-is-lowercase")), anyString(), any(), anyString());
    }

    @Test
    void aDisabledPlatformRuleIsSkipped() {
        stubPlatformRules(new RuleDefinition(PlatformRules.ORG_KEY, "off", "off", null, "Order", "false",
                Severity.ERROR, null, null, null, false, false, List.of()));

        assertThat(evaluateObject.execute("demo", "Order", ENTITY).passed()).isTrue();
        verifyNoInteractions(ruleEngine);
    }

    @Test
    void evaluatingAsThePlatformDoesNotCountItsRulesTwice() {
        stubPlatformRules(platformRule("id-is-lowercase", Severity.ERROR));
        when(ruleEngine.evaluate(any(), anyString(), any(), anyString())).thenReturn(false);

        assertThat(evaluateObject.execute(PlatformRules.ORG_KEY, "Order", ENTITY).violations()).hasSize(1);
        verify(repository, times(1)).findByOrgKeyAndContextAndChannel(PlatformRules.ORG_KEY, "Order", Channel.RELEASED);
    }

    private void stubPlatformRules(RuleDefinition... rules) {
        when(repository.findByOrgKeyAndContextAndChannel(PlatformRules.ORG_KEY, "Order", Channel.RELEASED)).thenReturn(List.of(rules));
    }

    private static RuleDefinition platformRule(String id, Severity severity) {
        return new RuleDefinition(PlatformRules.ORG_KEY, id, id, null, "Order", "entity.quantity <= 5",
                severity, "platform says no", null, null, false, true, List.of());
    }

    private void stubRules(RuleDefinition... rules) {
        when(repository.findByOrgKeyAndContextAndChannel("demo", "Order", Channel.RELEASED)).thenReturn(List.of(rules));
    }

    private static RuleDefinition rule(String id, Severity severity, String message,
                                       String translocoId, boolean enabled) {
        return new RuleDefinition("demo", id, id, null, "Order", "entity.quantity <= 5",
                severity, message, translocoId, null, false, enabled, List.of());
    }
}
