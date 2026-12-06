package com.processpuzzle.state.adapter.inbound;

import com.processpuzzle.core.definition.CanonicalJson;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionRuleEvaluator;
import com.processpuzzle.core.definition.DefinitionRuleProblems;
import com.processpuzzle.core.definition.DefinitionReference;
import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ProblemResolution;
import com.processpuzzle.core.definition.ReleaseCandidate;
import com.processpuzzle.core.definition.ReleaseParticipant;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.state.domain.DiagramDefinition;
import com.processpuzzle.state.domain.DiagramDefinitionRepository;
import com.processpuzzle.state.domain.State;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import com.processpuzzle.state.usecase.StateMachineReleaser;
import com.processpuzzle.state.usecase.port.EntityObjectGateway;
import com.processpuzzle.state.usecase.port.EntityObjectSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Releases state machines, each together with the layout drawn for it, keyed by the entity type it governs.
 *
 * <p><strong>What it refuses.</strong> The objects an entity type holds carry their current state in the machine's
 * state attribute, and are not migrated from one release to the next. So, while objects of the type exist:
 * <ul>
 *   <li>a state removed while objects are in it is an error — they would sit in a state the machine no longer has;</li>
 *   <li>a changed state attribute is an error while objects hold no state of the machine under the new one — their
 *   state is stored under the old one;</li>
 *   <li>a machine removed is a warning — its objects keep their state value, but nothing governs it any longer.</li>
 * </ul>
 * A renamed state is a removal and an addition, and is judged as such. A state removed while objects are in it can be
 * resolved by moving them to a state of the draft, which the problem offers as a migration step. A changed layout alone is never a problem.
 */
@Component
public class StateMachineReleaseParticipant implements ReleaseParticipant {

    /** The rule context the state machine designer's descriptor names, which is what a rule for a machine declares. */
    static final String RULE_CONTEXT = "State Machine Definition";

    /** base-entity's migration operation that maps an attribute's values, the state attribute's among them. */
    static final String MAP_VALUES = "mapValues";

    private final StateMachineDefinitionRepository machines;
    private final DiagramDefinitionRepository diagrams;
    private final StateMachineReleaser releaser;
    private final EntityObjectGateway objects;
    private final StateMapper mapper;
    private final DefinitionRuleEvaluator rules;

    public StateMachineReleaseParticipant(StateMachineDefinitionRepository machines, DiagramDefinitionRepository diagrams,
                                          StateMachineReleaser releaser, EntityObjectGateway objects,
                                          StateMapper mapper, ObjectProvider<DefinitionRuleEvaluator> rules) {
        this.machines = machines;
        this.diagrams = diagrams;
        this.releaser = releaser;
        this.objects = objects;
        this.mapper = mapper;
        this.rules = rules.getIfAvailable(() -> DefinitionRuleEvaluator.NONE);
    }

    @Override
    public String kind() {
        return DefinitionKinds.STATE;
    }

    @Override
    public int order() {
        return DefinitionKinds.STATE_ORDER;
    }

    @Override
    public Set<String> drafts(String orgKey) {
        Set<String> entityNames = new TreeSet<>(machinesOf(orgKey, Channel.DRAFT).keySet());
        entityNames.addAll(diagramsOf(orgKey, Channel.DRAFT).keySet());
        return entityNames;
    }

    @Override
    public List<PendingChange> pending(String orgKey) {
        Map<String, StateMachineDefinition> draftMachines = machinesOf(orgKey, Channel.DRAFT);
        Map<String, StateMachineDefinition> releasedMachines = machinesOf(orgKey, Channel.RELEASED);
        Map<String, DiagramDefinition> draftDiagrams = diagramsOf(orgKey, Channel.DRAFT);
        Map<String, DiagramDefinition> releasedDiagrams = diagramsOf(orgKey, Channel.RELEASED);
        // A layout saved before its machine is still a draft the release carries (StateMachineReleaser
        // releases it), so it has to count as a change too.
        Set<String> entityNames = new TreeSet<>(draftMachines.keySet());
        entityNames.addAll(releasedMachines.keySet());
        entityNames.addAll(draftDiagrams.keySet());
        entityNames.addAll(releasedDiagrams.keySet());

        List<PendingChange> pending = new ArrayList<>();
        for (String entityName : entityNames) {
            PendingChange change = PendingChange.between(kind(), entityName,
                    fingerprint(draftMachines.get(entityName), draftDiagrams.get(entityName)),
                    fingerprint(releasedMachines.get(entityName), releasedDiagrams.get(entityName)));
            if (change != null) {
                pending.add(change);
            }
        }
        return pending;
    }

    @Override
    public List<DefinitionReference> references(String orgKey) {
        return machinesOf(orgKey, Channel.DRAFT).keySet().stream()
                .map(entityName -> DefinitionReference.required(kind(), entityName, DefinitionKinds.ENTITY, entityName))
                .toList();
    }

    @Override
    public List<ReleaseProblem> check(String orgKey, ReleaseCandidate candidate) {
        Map<String, StateMachineDefinition> drafts = machinesOf(orgKey, Channel.DRAFT);
        List<ReleaseProblem> problems = new ArrayList<>();
        // A draft is saved before it has states, so the release is where a state-less machine is refused.
        for (StateMachineDefinition draft : drafts.values()) {
            if (draft.getStates() == null || draft.getStates().isEmpty()) {
                problems.add(ReleaseProblem.error(kind(), draft.getEntityName(), "state.release.noStates",
                        "The state machine has no states, so it cannot be released. Add at least one state first."));
            }
        }
        problems.addAll(brokenRules(orgKey, drafts));
        for (StateMachineDefinition current : machinesOf(orgKey, Channel.RELEASED).values()) {
            StateMachineDefinition draft = drafts.get(current.getEntityName());
            if (draft != null && machineContent(draft).equals(machineContent(current))) {
                continue;
            }
            List<EntityObjectSnapshot> governed = objects.findObjects(orgKey, current.getEntityName());
            if (!governed.isEmpty()) {
                problems.addAll(problemsFor(current, draft, governed));
            }
        }
        return problems;
    }

    /**
     * What the rules for a state machine — the platform's and the organization's — find in each draft this release
     * changes. An unchanged machine is live already, and refusing it now would block every release.
     */
    private List<ReleaseProblem> brokenRules(String orgKey, Map<String, StateMachineDefinition> drafts) {
        List<ReleaseProblem> problems = new ArrayList<>();
        for (PendingChange change : pending(orgKey)) {
            StateMachineDefinition draft = drafts.get(change.key());
            if (draft != null) {
                problems.addAll(DefinitionRuleProblems.of(rules, orgKey, RULE_CONTEXT, kind(), draft.getEntityName(),
                        mapper.toModel(draft)));
            }
        }
        return problems;
    }

    private List<ReleaseProblem> problemsFor(StateMachineDefinition current, StateMachineDefinition draft,
                                             List<EntityObjectSnapshot> governed) {
        String entityName = current.getEntityName();
        if (draft == null) {
            return List.of(ReleaseProblem.warning(kind(), entityName, "state.release.machineRemoved",
                    "'%s' loses its state machine; its %d object(s) keep their state, but nothing governs it any longer."
                            .formatted(entityName, governed.size()))
                    .about(null, (long) governed.size()));
        }
        Set<String> kept = draft.getStates().stream().map(State::key).collect(Collectors.toSet());
        if (!Objects.equals(current.getStateAttributeKey(), draft.getStateAttributeKey())) {
            long misread = governed.stream()
                    .map(object -> object.attribute(draft.getStateAttributeKey()))
                    .filter(state -> state == null || !kept.contains(state.toString()))
                    .count();
            if (misread == 0) {
                return List.of();
            }
            return List.of(ReleaseProblem.error(kind(), entityName, "state.release.stateAttributeChanged",
                    "'%s' keeps its state in '%s'; %d object(s) hold no state of the machine in '%s', where it would be read from instead."
                            .formatted(entityName, current.getStateAttributeKey(), misread,
                                    draft.getStateAttributeKey()))
                    .about(draft.getStateAttributeKey(), misread));
        }
        Map<String, Long> inState = governed.stream()
                .map(object -> object.attribute(current.getStateAttributeKey()))
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Object::toString, Collectors.counting()));
        List<ReleaseProblem> problems = new ArrayList<>();
        current.getStates().stream()
                .map(State::key)
                .filter(stateKey -> !kept.contains(stateKey) && inState.getOrDefault(stateKey, 0L) > 0)
                .forEach(stateKey -> problems.add(ReleaseProblem.error(kind(), entityName, "state.release.stateRemovedWithObjects",
                        "'%s' removes state '%s', which %d object(s) are in; move them out of it first."
                                .formatted(entityName, stateKey, inState.get(stateKey)))
                        .about(stateKey, inState.get(stateKey))
                        .resolvableBy(List.of(moveOutOf(draft, stateKey)))));
        return problems;
    }

    /**
     * Moving the objects in {@code stateKey} to a state of the draft: base-entity's {@code mapValues} on the state
     * attribute, since an object's state is an attribute value like any other.
     */
    private static ProblemResolution moveOutOf(StateMachineDefinition draft, String stateKey) {
        MigrationStep step = new MigrationStep(null, DefinitionKinds.ENTITY, draft.getEntityName(), MAP_VALUES,
                draft.getStateAttributeKey(), Map.of());
        return ProblemResolution.asking(step, "mapping." + stateKey, "text",
                draft.getStates().stream().map(State::key).toList());
    }

    @Override
    public void release(String orgKey) {
        releaser.releaseAll(orgKey);
    }

    private Map<String, StateMachineDefinition> machinesOf(String orgKey, Channel channel) {
        return byEntityName(machines.findByOrgKeyAndChannel(orgKey, channel), StateMachineDefinition::getEntityName);
    }

    private Map<String, DiagramDefinition> diagramsOf(String orgKey, Channel channel) {
        return byEntityName(diagrams.findByOrgKeyAndChannel(orgKey, channel), DiagramDefinition::getEntityName);
    }

    private static <T> Map<String, T> byEntityName(List<T> rows, Function<T, String> entityName) {
        return rows.stream().collect(Collectors.toMap(entityName, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    /** The machine and its layout as one definition; {@code null} when there is neither. */
    static String fingerprint(StateMachineDefinition machine, DiagramDefinition diagram) {
        if (machine == null && diagram == null) {
            return null;
        }
        Map<String, Object> content = new LinkedHashMap<>();
        if (machine != null) {
            content.put("machine", machineContent(machine));
        }
        if (diagram != null) {
            Map<String, Object> layout = new LinkedHashMap<>();
            layout.put("nodes", diagram.getNodes());
            layout.put("edges", diagram.getEdges());
            layout.put("viewport", diagram.getViewport());
            content.put("diagram", layout);
        }
        return CanonicalJson.of(content, Set.of());
    }

    /** The authored content only: neither the channel, nor the version and timestamps every save moves. */
    private static Map<String, Object> machineContent(StateMachineDefinition machine) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("name", machine.getName());
        content.put("description", machine.getDescription());
        content.put("stateAttributeKey", machine.getStateAttributeKey());
        content.put("initialStateKey", machine.getInitialStateKey());
        content.put("states", machine.getStates());
        content.put("transitions", machine.getTransitions());
        return content;
    }
}
