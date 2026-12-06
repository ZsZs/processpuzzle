package com.processpuzzle.workflow.definition.adapters.inbound.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.DefinitionKinds;
import com.processpuzzle.core.definition.DefinitionReference;
import com.processpuzzle.core.definition.DefinitionRuleEvaluator;
import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.shared.event.EventParameterType;
import com.processpuzzle.workflow.definition.domain.ArtifactDefinition;
import com.processpuzzle.workflow.definition.domain.ArtifactDefinitionRepository;
import com.processpuzzle.workflow.definition.domain.ArtifactType;
import com.processpuzzle.workflow.definition.domain.DiagramViewport;
import com.processpuzzle.workflow.definition.domain.EventDirection;
import com.processpuzzle.workflow.definition.domain.EventUse;
import com.processpuzzle.workflow.definition.domain.RoleDefinition;
import com.processpuzzle.workflow.definition.domain.RoleDefinitionRepository;
import com.processpuzzle.workflow.definition.domain.RoleUse;
import com.processpuzzle.workflow.definition.domain.TaskArtifactState;
import com.processpuzzle.workflow.definition.domain.TaskDefinition;
import com.processpuzzle.workflow.definition.domain.TaskDefinitionRepository;
import com.processpuzzle.workflow.definition.domain.TaskUse;
import com.processpuzzle.workflow.definition.domain.ToolDefinition;
import com.processpuzzle.workflow.definition.domain.ToolDefinitionRepository;
import com.processpuzzle.workflow.definition.domain.Workflow;
import com.processpuzzle.workflow.definition.domain.WorkflowDiagram;
import com.processpuzzle.workflow.definition.domain.WorkflowDiagramRepository;
import com.processpuzzle.workflow.definition.domain.WorkflowRepository;
import com.processpuzzle.workflow.definition.domain.event.RoleDefinitionChangedEvent;
import com.processpuzzle.workflow.definition.domain.event.RoleDefinitionDeletedEvent;
import com.processpuzzle.workflow.definition.domain.event.WorkflowChangedEvent;
import com.processpuzzle.workflow.definition.usecases.inbound.ImportOutcome;
import com.processpuzzle.workflow.definition.usecases.outbound.CatalogParameter;
import com.processpuzzle.workflow.definition.usecases.outbound.CatalogStateChange;
import com.processpuzzle.workflow.definition.adapters.inbound.WorkflowDefinitionMapper;
import com.processpuzzle.workflow.definition.usecases.outbound.ActiveWorkflowInstanceExistencePort;
import com.processpuzzle.workflow.definition.usecases.outbound.EventCatalogPort;
import com.processpuzzle.workflow.definition.usecases.outbound.StateMachineCatalogPort;
import com.processpuzzle.workflow.execution.domain.TaskInstance;
import com.processpuzzle.workflow.execution.domain.TaskInstanceRepository;
import com.processpuzzle.workflow.execution.domain.TaskInstanceStatus;
import com.processpuzzle.workflow.execution.domain.WorkflowInstance;
import com.processpuzzle.workflow.execution.domain.WorkflowInstanceRepository;
import com.processpuzzle.workflow.execution.domain.WorkflowInstanceStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Releasing the workflow definitions over a real repository and real transactions: the catalogue kinds share one
 * mechanism ({@link DefinitionReleaseParticipant}), the workflow carries its diagram, and the release, not a draft's
 * save, announces what the role directory and the start timers follow.
 */
@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow-release;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@EntityScan({"com.processpuzzle.workflow.execution.domain", "com.processpuzzle.workflow.definition.domain"})
@EnableJpaRepositories({"com.processpuzzle.workflow.execution.domain", "com.processpuzzle.workflow.definition.domain"})
@Import({ArtifactReleaseParticipant.class, RoleReleaseParticipant.class, ToolReleaseParticipant.class,
        TaskReleaseParticipant.class, WorkflowReleaseParticipant.class, ReleaseImportedWorkflows.class,
        WorkflowDefinitionMapper.class, WorkflowReleaseParticipantsTest.Announcements.class,
        WorkflowReleaseParticipantsTest.Rules.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WorkflowReleaseParticipantsTest {

    private static final String ORG = "my-org";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }

        @Bean
        ActiveWorkflowInstanceExistencePort activeInstances() {
            return org.mockito.Mockito.mock(ActiveWorkflowInstanceExistencePort.class);
        }

        /** base-state's order machine, as far as the release reads it: it confirms or cancels a draft. */
        @Bean
        StateMachineCatalogPort stateMachineCatalog() {
            StateMachineCatalogPort.Machine order = new StateMachineCatalogPort.Machine("order", List.of("DRAFT", "CONFIRMED", "CANCELLED"),
                    List.of(new StateMachineCatalogPort.Transition("confirm", "Confirm", "DRAFT", "CONFIRMED"),
                            new StateMachineCatalogPort.Transition("cancel-draft", "Cancel (from Draft)", "DRAFT", "CANCELLED")));
            return (orgKey, stateMachineId) -> "order".equals(stateMachineId) ? Optional.of(order) : Optional.empty();
        }

        /**
         * base-event's catalog, as far as the release reads it: OrderCancelledEvent is the order entering CANCELLED, and
         * InvoiceIssued requires an invoiceNumber.
         */
        @Bean
        EventCatalogPort eventCatalog() {
            return new EventCatalogPort() {
                @Override
                public boolean exists(String orgKey, String eventDefinitionId) {
                    return true;
                }

                @Override
                public Optional<CatalogStateChange> stateChangeOf(String orgKey, String eventDefinitionId) {
                    return "OrderCancelledEvent".equals(eventDefinitionId) ? Optional.of(new CatalogStateChange("order", "CANCELLED"))
                            : Optional.empty();
                }

                @Override
                public List<CatalogParameter> draftParametersOf(String orgKey, String eventDefinitionId) {
                    return "InvoiceIssued".equals(eventDefinitionId)
                            ? List.of(new CatalogParameter("invoiceNumber", EventParameterType.STRING, null, true))
                            : List.of();
                }
            };
        }
    }

    /** What the release announced, in order. */
    static class Announcements {
        final List<Object> events = new ArrayList<>();

        @EventListener
        void on(RoleDefinitionChangedEvent event) {
            events.add(event);
        }

        @EventListener
        void on(RoleDefinitionDeletedEvent event) {
            events.add(event);
        }

        @EventListener
        void on(WorkflowChangedEvent event) {
            events.add(event);
        }
    }

    /** The rules for a workflow, as the test sets them; remembers what it was asked about. */
    static class Rules implements DefinitionRuleEvaluator {
        final List<Finding> findings = new ArrayList<>();
        final List<String> asked = new ArrayList<>();

        @Override
        public List<Finding> evaluate(String orgKey, String context, Map<String, Object> definition) {
            asked.add(orgKey + "/" + context + "/" + definition.get("id"));
            return findings;
        }
    }

    @Autowired private Rules rules;
    @Autowired private ArtifactReleaseParticipant artifacts;
    @Autowired private ToolReleaseParticipant tools;
    @Autowired private ReleaseImportedWorkflows releaseImported;
    @Autowired private ToolDefinitionRepository toolRepository;
    @Autowired private RoleReleaseParticipant roles;
    @Autowired private TaskReleaseParticipant tasks;
    @Autowired private WorkflowReleaseParticipant workflows;
    @Autowired private RoleDefinitionRepository roleRepository;
    @Autowired private TaskDefinitionRepository taskRepository;
    @Autowired private ArtifactDefinitionRepository artifactRepository;
    @Autowired private WorkflowRepository workflowRepository;
    @Autowired private WorkflowDiagramRepository diagramRepository;
    @Autowired private WorkflowInstanceRepository instanceRepository;
    @Autowired private TaskInstanceRepository taskInstanceRepository;
    @Autowired private Announcements announcements;
    @Autowired private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        taskInstanceRepository.deleteAll();
        instanceRepository.deleteAll();
        diagramRepository.deleteAll();
        workflowRepository.deleteAll();
        taskRepository.deleteAll();
        roleRepository.deleteAll();
        artifactRepository.deleteAll();
        toolRepository.deleteAll();
        announcements.events.clear();
        rules.findings.clear();
        rules.asked.clear();
    }

    @Test
    void aRoleIsReleasedInPlace_andTheReleaseAnnouncesItForTheDirectory() {
        save(roleRepository, role("reviewer", "Reviewer"));
        assertThat(roles.pending(ORG)).extracting(PendingChange::key, PendingChange::change)
                .containsExactly(tuple("reviewer", PendingChange.Change.ADDED));

        release(() -> roles.release(ORG));
        RoleDefinition released = roleRepository.findByOrgKeyAndIdAndChannel(ORG, "reviewer", Channel.RELEASED).orElseThrow();
        assertThat(released.getName()).isEqualTo("Reviewer");
        assertThat(roles.pending(ORG)).isEmpty();
        assertThat(announcements.events).containsExactly(new RoleDefinitionChangedEvent(ORG, "reviewer", "Reviewer", null));

        transaction.executeWithoutResult(status -> {
            RoleDefinition draft = roleRepository.findByOrgKeyAndIdAndChannel(ORG, "reviewer", Channel.DRAFT).orElseThrow();
            draft.setName("Senior reviewer");
            roleRepository.save(draft);
        });
        release(() -> roles.release(ORG));
        assertThat(roleRepository.findByOrgKeyAndIdAndChannel(ORG, "reviewer", Channel.RELEASED).orElseThrow().getVersion())
                .isEqualTo(released.getVersion() + 1);

        transaction.executeWithoutResult(status ->
                roleRepository.delete(roleRepository.findByOrgKeyAndIdAndChannel(ORG, "reviewer", Channel.DRAFT).orElseThrow()));
        release(() -> roles.release(ORG));
        assertThat(roleRepository.findByOrgKeyAndIdAndChannel(ORG, "reviewer", Channel.RELEASED)).isEmpty();
        assertThat(announcements.events).endsWith(new RoleDefinitionDeletedEvent(ORG, "reviewer"));
    }

    /** An unchanged draft is not written again, nor announced again. */
    @Test
    void releasingWhatIsAlreadyReleasedChangesAndAnnouncesNothing() {
        save(roleRepository, role("reviewer", "Reviewer"));
        release(() -> roles.release(ORG));
        announcements.events.clear();

        release(() -> roles.release(ORG));

        assertThat(announcements.events).isEmpty();
    }

    @Test
    void aWorkflowCarriesItsDiagram_andAMovedLayoutIsAPendingChange() {
        save(workflowRepository, workflow("approval"));
        save(diagramRepository, diagram("approval", 1));
        release(() -> workflows.release(ORG));

        assertThat(diagramRepository.findByOrgKeyAndWorkflowIdAndChannel(ORG, "approval", Channel.RELEASED)).get()
                .extracting(WorkflowDiagram::getViewport).isEqualTo(new DiagramViewport(1, 1, 1));
        assertThat(announcements.events).containsExactly(new WorkflowChangedEvent(ORG, "approval", false));
        assertThat(workflows.pending(ORG)).isEmpty();

        transaction.executeWithoutResult(status -> {
            WorkflowDiagram draft = diagramRepository.findByOrgKeyAndWorkflowIdAndChannel(ORG, "approval", Channel.DRAFT).orElseThrow();
            draft.replaceLayout(draft.getNodes(), draft.getEdges(), new DiagramViewport(2, 2, 1));
            diagramRepository.save(draft);
        });
        assertThat(workflows.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.CHANGED);

        release(() -> workflows.release(ORG));
        assertThat(diagramRepository.findByOrgKeyAndWorkflowIdAndChannel(ORG, "approval", Channel.RELEASED)).get()
                .extracting(WorkflowDiagram::getViewport).isEqualTo(new DiagramViewport(2, 2, 1));
    }

    /** A layout is its workflow's draft: released with it, reported with it. */
    @Test
    void aDraftLayoutIsADraftOfItsWorkflow() {
        save(diagramRepository, diagram("approval", 1));

        assertThat(workflows.drafts(ORG)).containsExactly("approval");
    }

    @Test
    void refusesToRemoveAWorkflowWhileItRuns_andATaskWhileItIsOpen() {
        save(workflowRepository, workflow("approval"));
        save(taskRepository, TaskDefinition.builder().orgKey(ORG).id("review").name("Review").build());
        release(() -> {
            tasks.release(ORG);
            workflows.release(ORG);
        });
        UUID instanceId = instanceRepository.saveAndFlush(WorkflowInstance.builder().orgKey(ORG).instanceNumber(1L)
                .workflowId("approval").workflowName("Approval").status(WorkflowInstanceStatus.ACTIVE)
                .startedAt(Instant.now()).build()).getId();
        taskInstanceRepository.saveAndFlush(TaskInstance.builder().orgKey(ORG).workflowInstanceId(instanceId)
                .taskDefinitionId("review").name("Review").status(TaskInstanceStatus.ACTIVE).build());

        transaction.executeWithoutResult(status -> {
            workflowRepository.delete(workflowRepository.findByOrgKeyAndIdAndChannel(ORG, "approval", Channel.DRAFT).orElseThrow());
            taskRepository.delete(taskRepository.findByOrgKeyAndIdAndChannel(ORG, "review", Channel.DRAFT).orElseThrow());
        });

        assertThat(workflows.check(ORG, null)).extracting(ReleaseProblem::key, ReleaseProblem::errorId)
                .containsExactly(tuple("approval", "workflow.release.workflowRemovedWhileRunning"));
        assertThat(tasks.check(ORG, null)).extracting(ReleaseProblem::key, ReleaseProblem::errorId)
                .containsExactly(tuple("review", "workflow.release.taskRemovedWhileOpen"));
    }

    /**
     * The order's machine can cancel it from DRAFT, where the review task waits on it: a workflow that does not say
     * what happens then is refused, and one that catches the cancellation on the task is not.
     */
    @Test
    void refusesAWorkflowLeavingATransitionOfItsArtifactUnhandled_untilItCatchesIt() {
        save(artifactRepository, ArtifactDefinition.builder().orgKey(ORG).id("order").name("Order")
                .artifactType(ArtifactType.ENTITY).artifactTypeId("order").stateMachineId("order").build());
        save(taskRepository, TaskDefinition.builder().orgKey(ORG).id("review").name("Review").inputs(List.of("order"))
                .outputs(List.of("order")).build());
        Workflow fulfillment = workflow("fulfillment");
        fulfillment.setTasks(List.of(TaskUse.builder().taskDefinitionId("review").artifactStates(List.of(TaskArtifactState.builder()
                .artifactDefinitionId("order").inputState("DRAFT").outputState("CONFIRMED").build())).build()));
        save(workflowRepository, fulfillment);

        assertThat(workflows.check(ORG, null)).singleElement().satisfies(problem -> {
            assertThat(problem.severity()).isEqualTo(ReleaseProblem.Severity.ERROR);
            assertThat(problem.key()).isEqualTo("fulfillment");
            assertThat(problem.errorId()).isEqualTo("workflow.release.unhandledStateTransition");
            assertThat(problem.message()).contains("'Review'", "'Order' in DRAFT", "'Cancel (from Draft)'", "CANCELLED");
        });

        transaction.executeWithoutResult(status -> {
            Workflow draft = workflowRepository.findByOrgKeyAndIdAndChannel(ORG, "fulfillment", Channel.DRAFT).orElseThrow();
            draft.setEvents(List.of(EventUse.builder().id("order-cancelled").eventDefinitionId("OrderCancelledEvent")
                    .direction(EventDirection.CATCH).attachedTo("review").interrupting(true).build()));
            workflowRepository.save(draft);
        });

        assertThat(workflows.check(ORG, null)).isEmpty();
    }

    /** A draft saved before its tasks were drawn is kept, but a release does not take it: a workflow with no task is refused. */
    @Test
    void refusesAWorkflowWithoutTasks() {
        save(workflowRepository, workflow("drawn-later"));

        assertThat(workflows.check(ORG, null)).singleElement().satisfies(problem -> {
            assertThat(problem.severity()).isEqualTo(ReleaseProblem.Severity.ERROR);
            assertThat(problem.errorId()).isEqualTo("workflow.release.noTasks");
        });
    }

    @Test
    void aBrokenRuleRefusesOrWarnsAtReleaseByItsOwnSeverity_andOnlyForAChangedWorkflow() {
        save(workflowRepository, workflow("drawn-later"));
        rules.findings.add(new DefinitionRuleEvaluator.Finding("id-is-lowercase", "Use lowercase ids.", null, DefinitionRuleEvaluator.Level.ERROR));
        rules.findings.add(new DefinitionRuleEvaluator.Finding("describe-it", "Add a description.", "rule.workflow.describeIt", DefinitionRuleEvaluator.Level.WARNING));

        assertThat(workflows.check(ORG, null))
                .extracting(ReleaseProblem::severity, ReleaseProblem::errorId)
                .contains(org.assertj.core.api.Assertions.tuple(ReleaseProblem.Severity.ERROR, "workflow.release.rule.id-is-lowercase"),
                        org.assertj.core.api.Assertions.tuple(ReleaseProblem.Severity.WARNING, "rule.workflow.describeIt"));
        assertThat(rules.asked).containsExactly("my-org/Workflow/drawn-later");
    }

    /**
     * A throw of InvoiceIssued needs its invoiceNumber: with nothing before it producing one it is refused, with only a
     * task before it — whose completion might — it is a warning, and naming it in the throw's mapping settles it.
     */
    @Test
    void checksThatAThrowCanFillItsEventsRequiredParameters() {
        save(taskRepository, TaskDefinition.builder().orgKey(ORG).id("issue").name("Issue").build());
        Workflow invoicing = workflow("invoicing");
        invoicing.setTasks(List.of(TaskUse.builder().taskDefinitionId("issue").build()));
        invoicing.setEvents(List.of(EventUse.builder().id("invoice-issued").eventDefinitionId("InvoiceIssued")
                .direction(EventDirection.THROW).build()));
        save(workflowRepository, invoicing);

        assertThat(workflows.check(ORG, null)).singleElement().satisfies(problem -> {
            assertThat(problem.severity()).isEqualTo(ReleaseProblem.Severity.ERROR);
            assertThat(problem.errorId()).isEqualTo("workflow.release.unfilledThrowParameter");
            assertThat(problem.subject()).isEqualTo("invoice-issued");
            assertThat(problem.message()).contains("'invoice-issued'", "'InvoiceIssued'", "'invoiceNumber'");
        });

        editDraft("invoicing", draft -> {
            draft.setTasks(List.of(TaskUse.builder().taskDefinitionId("issue").build()));
            draft.getEvents().getFirst().setDependsOn(List.of("issue"));
        });
        assertThat(workflows.check(ORG, null)).singleElement().satisfies(problem -> {
            assertThat(problem.severity()).isEqualTo(ReleaseProblem.Severity.WARNING);
            assertThat(problem.errorId()).isEqualTo("workflow.release.throwParameterFromTaskOnly");
        });

        editDraft("invoicing", draft -> draft.getEvents().getFirst().setPayloadMapping(Map.of("invoiceNumber", "$.number")));
        assertThat(workflows.check(ORG, null)).isEmpty();
    }

    private void editDraft(String workflowId, Consumer<Workflow> edit) {
        transaction.executeWithoutResult(status -> {
            Workflow draft = workflowRepository.findByOrgKeyAndIdAndChannel(ORG, workflowId, Channel.DRAFT).orElseThrow();
            edit.accept(draft);
            workflowRepository.save(draft);
        });
    }

    @Test
    void aWorkflowRefersToItsCatalogue_andATaskToItsRoles() {
        Workflow approval = workflow("approval");
        approval.setRoles(List.of(new RoleUse("reviewer")));
        approval.setTasks(List.of(TaskUse.builder().taskDefinitionId("review").performedBy("reviewer").build()));
        save(workflowRepository, approval);
        save(taskRepository, TaskDefinition.builder().orgKey(ORG).id("review").name("Review")
                .performedByRoles(List.of("reviewer")).inputs(List.of("order")).build());
        save(artifactRepository, ArtifactDefinition.builder().orgKey(ORG).id("order").name("Order")
                .artifactType(ArtifactType.ENTITY).artifactTypeId("Order").build());

        assertThat(workflows.references(ORG)).extracting(DefinitionReference::toKind, DefinitionReference::toKey)
                .containsExactlyInAnyOrder(tuple(DefinitionKinds.ROLE, "reviewer"), tuple(DefinitionKinds.TASK, "review"));
        assertThat(tasks.references(ORG)).extracting(DefinitionReference::toKind, DefinitionReference::toKey)
                .containsExactlyInAnyOrder(tuple(DefinitionKinds.ROLE, "reviewer"), tuple(DefinitionKinds.ARTIFACT, "order"));
    }

    /** The catalogue kinds share the mechanism; an artifact names its entity type and its state machine. */
    @Test
    void artifactsAndToolsAreReleasedLikeTheRestOfTheCatalogue() {
        save(artifactRepository, ArtifactDefinition.builder().orgKey(ORG).id("order").name("Order")
                .artifactType(ArtifactType.ENTITY).artifactTypeId("Order").stateMachineId("order").build());
        save(toolRepository, ToolDefinition.builder().orgKey(ORG).id("erp").name("ERP").baseUrl("https://erp.example.com").build());
        assertThat(artifacts.references(ORG)).extracting(DefinitionReference::toKind, DefinitionReference::toKey)
                .containsExactly(tuple(DefinitionKinds.ENTITY, "Order"), tuple(DefinitionKinds.STATE, "order"));
        assertThat(tools.references(ORG)).isEmpty();
        assertThat(tools.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.ADDED);

        release(() -> {
            artifacts.release(ORG);
            tools.release(ORG);
        });
        assertThat(artifactRepository.findByOrgKeyAndIdAndChannel(ORG, "order", Channel.RELEASED)).get()
                .extracting(ArtifactDefinition::getArtifactTypeId).isEqualTo("Order");
        assertThat(toolRepository.findByOrgKeyAndIdAndChannel(ORG, "erp", Channel.RELEASED)).get()
                .extracting(ToolDefinition::getBaseUrl).isEqualTo("https://erp.example.com");

        transaction.executeWithoutResult(status -> {
            ToolDefinition draft = toolRepository.findByOrgKeyAndIdAndChannel(ORG, "erp", Channel.DRAFT).orElseThrow();
            draft.setBaseUrl("https://erp2.example.com");
            toolRepository.save(draft);
            artifactRepository.delete(artifactRepository.findByOrgKeyAndIdAndChannel(ORG, "order", Channel.DRAFT).orElseThrow());
        });
        assertThat(tools.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.CHANGED);
        assertThat(artifacts.pending(ORG)).extracting(PendingChange::change).containsExactly(PendingChange.Change.REMOVED);

        release(() -> {
            artifacts.release(ORG);
            tools.release(ORG);
        });
        assertThat(artifactRepository.findByOrgKeyAndIdAndChannel(ORG, "order", Channel.RELEASED)).isEmpty();
        assertThat(toolRepository.findByOrgKeyAndIdAndChannel(ORG, "erp", Channel.RELEASED)).get()
                .extracting(ToolDefinition::getBaseUrl).isEqualTo("https://erp2.example.com");
    }

    /** What a seed loader does with an import: release what it wrote, every kind, and nothing else. */
    @Test
    void releasingAnImportReleasesWhatItWroteOnly() {
        save(artifactRepository, ArtifactDefinition.builder().orgKey(ORG).id("order").name("Order")
                .artifactType(ArtifactType.ENTITY).build());
        save(roleRepository, role("reviewer", "Reviewer"));
        save(roleRepository, role("designer-draft", "Not imported"));
        save(toolRepository, ToolDefinition.builder().orgKey(ORG).id("erp").name("ERP").baseUrl("https://erp.example.com").build());
        save(taskRepository, TaskDefinition.builder().orgKey(ORG).id("review").name("Review").build());
        save(workflowRepository, workflow("approval"));
        ImportOutcome outcome = new ImportOutcome(5, 0, List.of(), java.util.Map.of(
                DefinitionKinds.ARTIFACT, List.of("order"), DefinitionKinds.ROLE, List.of("reviewer"),
                DefinitionKinds.TOOL, List.of("erp"), DefinitionKinds.TASK, List.of("review"),
                DefinitionKinds.WORKFLOW, List.of("approval")));

        releaseImported.release(ORG, outcome);

        assertThat(roles.pending(ORG)).extracting(PendingChange::key).containsExactly("designer-draft");
        assertThat(artifacts.pending(ORG)).isEmpty();
        assertThat(tools.pending(ORG)).isEmpty();
        assertThat(tasks.pending(ORG)).isEmpty();
        assertThat(workflows.pending(ORG)).isEmpty();
        assertThat(outcome.written(DefinitionKinds.EVENT)).isEmpty();
    }

    private void release(Runnable release) {
        transaction.executeWithoutResult(status -> release.run());
    }

    private <T> void save(org.springframework.data.jpa.repository.JpaRepository<T, ?> repository, T row) {
        transaction.executeWithoutResult(status -> repository.save(row));
    }

    private static RoleDefinition role(String id, String name) {
        return RoleDefinition.builder().orgKey(ORG).id(id).name(name).build();
    }

    private static Workflow workflow(String id) {
        return Workflow.builder().orgKey(ORG).id(id).name(id).build();
    }

    private static WorkflowDiagram diagram(String workflowId, double zoom) {
        return WorkflowDiagram.builder().orgKey(ORG).workflowId(workflowId).viewport(new DiagramViewport(zoom, zoom, 1)).build();
    }
}
