package com.processpuzzle.state.usecase.service;

import com.processpuzzle.state.domain.ActionRef;
import com.processpuzzle.state.domain.GuardRef;
import com.processpuzzle.state.domain.State;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.Transition;
import com.processpuzzle.state.usecase.AvailableTransitionProjection;
import com.processpuzzle.state.usecase.TransitionOutcome;
import com.processpuzzle.state.usecase.port.EntityObjectSnapshot;
import com.processpuzzle.state.usecase.port.GuardResult;
import com.processpuzzle.state.usecase.port.TransitionAction;
import com.processpuzzle.state.usecase.port.TransitionContext;
import com.processpuzzle.state.usecase.port.TransitionGuard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resolves {@code (currentStateKey, triggerKey) -> Transition} and runs its guards/actions.
 * Shared by {@code GetEntityObjectState} (dry run: guards only, no actions, side-effect-free) and
 * {@code FireStateTransition} (guards then actions, the only call that is authoritative) — see
 * {@link TransitionGuard} for why a guard implementation must be safe to call from both. The
 * organization supplied by the operation is preserved in each transition context; it can differ
 * from the definition's organization when a common provides a shared machine.
 */
@Component
public class StateMachineEngine {

    private final GuardActionResolver guardActionResolver;

    public StateMachineEngine(GuardActionResolver guardActionResolver) {
        this.guardActionResolver = guardActionResolver;
    }

    /**
     * Every transition declared from {@code currentStateKey}, each with its guards evaluated
     * (dry run — no actions run) against {@code snapshot}. See {@code
     * EntityObjectStateProjection.availableTransitions} for the staleness caveat this dry run
     * carries.
     */
    public List<AvailableTransitionProjection> availableTransitions(
            StateMachineDefinition definition, String orgKey, UUID objectId,
            String currentStateKey, EntityObjectSnapshot snapshot) {
        List<AvailableTransitionProjection> result = new ArrayList<>();
        for (Transition transition : definition.transitionsFrom(currentStateKey)) {
            GuardOutcome outcome = evaluateGuards(definition, orgKey, transition, objectId, snapshot, null);
            result.add(new AvailableTransitionProjection(
                    transition.key(), transition.triggerKey(), transition.targetStateKey(),
                    outcome.allowed(), outcome.blockedReason()));
        }
        return result;
    }

    /**
     * Resolves {@code triggerKey} against {@code currentStateKey}, evaluates guards (AND
     * semantics, short-circuiting on the first rejection), and — only if every guard passes —
     * runs actions in declaration order. Does not write anything: {@code FireStateTransition}
     * calls {@code EntityObjectGateway.updateStateAttribute} itself once this returns a
     * successful outcome, keeping the write (and the optimistic-lock check that guards it) in the
     * use case rather than the engine.
     *
     * @throws com.processpuzzle.state.usecase.exception.UnknownTriggerException if {@code
     *         triggerKey} matches no transition anywhere on the machine, not just from the current
     *         state — see that exception's javadoc for the distinction from a normal rejection
     */
    public TransitionOutcome fire(StateMachineDefinition definition, String orgKey, UUID objectId,
                                   String currentStateKey, String triggerKey,
                                   EntityObjectSnapshot snapshot, Map<String, Object> requestContext) {
        boolean triggerExistsAnywhere = definition.getTransitions().stream()
                .anyMatch(t -> t.triggerKey().equals(triggerKey));
        if (!triggerExistsAnywhere) {
            throw new com.processpuzzle.state.usecase.exception.UnknownTriggerException(definition.getEntityName(), triggerKey);
        }

        Transition matching = definition.transitionsFrom(currentStateKey).stream()
                .filter(t -> t.triggerKey().equals(triggerKey))
                .findFirst()
                .orElse(null);
        if (matching == null) {
            return TransitionOutcome.rejected(currentStateKey, null,
                    "No transition for trigger '" + triggerKey + "' from state '" + currentStateKey + "'");
        }

        GuardOutcome guardOutcome = evaluateGuards(definition, orgKey, matching, objectId, snapshot, requestContext);
        if (!guardOutcome.allowed()) {
            return TransitionOutcome.rejected(currentStateKey, matching.key(), guardOutcome.blockedReason());
        }

        List<String> executed = new ArrayList<>();
        for (ActionRef actionRef : matching.actions()) {
            TransitionAction action = guardActionResolver.resolveAction(actionRef.beanName());
            TransitionContext context = contextFor(
                    definition, orgKey, matching, objectId, snapshot, requestContext, actionRef.params());
            action.execute(context);
            executed.add(actionRef.beanName());
        }

        return TransitionOutcome.success(currentStateKey, matching.targetStateKey(), matching.key(), executed);
    }

    private GuardOutcome evaluateGuards(StateMachineDefinition definition, String orgKey, Transition transition,
                                         UUID objectId, EntityObjectSnapshot snapshot,
                                         Map<String, Object> requestContext) {
        for (GuardRef guardRef : transition.guards()) {
            TransitionGuard guard = guardActionResolver.resolveGuard(guardRef.beanName());
            TransitionContext context = contextFor(
                    definition, orgKey, transition, objectId, snapshot, requestContext, guardRef.params());
            GuardResult result = guard.evaluate(context);
            if (!result.isAllowed()) {
                return new GuardOutcome(false, result.reason());
            }
        }
        return new GuardOutcome(true, null);
    }

    private TransitionContext contextFor(StateMachineDefinition definition, String orgKey, Transition transition,
                                          UUID objectId, EntityObjectSnapshot snapshot,
                                          Map<String, Object> requestContext, Map<String, Object> guardParams) {
        State source = definition.findState(transition.sourceStateKey()).orElse(null);
        State target = definition.findState(transition.targetStateKey()).orElse(null);
        return new TransitionContext(orgKey, objectId, definition.getEntityName(),
                source, target, snapshot, guardParams, requestContext);
    }

    private record GuardOutcome(boolean allowed, String blockedReason) {
    }
}
