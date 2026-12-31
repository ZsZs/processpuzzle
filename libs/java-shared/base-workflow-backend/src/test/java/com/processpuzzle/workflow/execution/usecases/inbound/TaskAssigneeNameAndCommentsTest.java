package com.processpuzzle.workflow.execution.usecases.inbound;

import com.processpuzzle.workflow.common.ConflictException;
import com.processpuzzle.workflow.common.ForbiddenException;
import com.processpuzzle.workflow.common.ValidationException;
import com.processpuzzle.workflow.definition.domain.RoleDefinition;
import com.processpuzzle.workflow.definition.domain.TaskDefinition;
import com.processpuzzle.workflow.definition.domain.TaskUse;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolveWorkflowUseCase;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolvedWorkflow;
import com.processpuzzle.workflow.execution.domain.TaskComment;
import com.processpuzzle.workflow.execution.domain.TaskInstance;
import com.processpuzzle.workflow.execution.domain.TaskInstanceRepository;
import com.processpuzzle.workflow.execution.domain.TaskInstanceStatus;
import com.processpuzzle.workflow.execution.domain.WorkflowInstance;
import com.processpuzzle.workflow.execution.domain.WorkflowInstanceRepository;
import com.processpuzzle.workflow.execution.usecases.outbound.ActingUserPort;
import com.processpuzzle.workflow.execution.usecases.outbound.RoleMembershipPort;
import com.processpuzzle.workflow.execution.usecases.outbound.UserNamePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Who holds a task, by name, and the notes left on it — see {@code AssignTaskUseCase} and {@link AddTaskCommentUseCase}. */
class TaskAssigneeNameAndCommentsTest {

    private static final String ORG = "org";
    private static final String TASK = "review-order";
    private static final UUID INSTANCE_ID = UUID.randomUUID();
    private static final Map<String, Object> CONTENT = Map.of("type", "doc");

    private final WorkflowInstanceRepository workflowInstances = mock(WorkflowInstanceRepository.class);
    private final ResolveWorkflowUseCase resolveWorkflow = mock(ResolveWorkflowUseCase.class);
    private final TaskInstanceRepository taskInstances = mock(TaskInstanceRepository.class);
    private final ActingUserPort principal = new ActingUserPort() {
        @Override
        public Optional<String> userId() {
            return Optional.of("user-1");
        }

        @Override
        public Optional<String> displayName() {
            return Optional.of("Ada Lovelace");
        }
    };
    private TaskInstance task;

    @BeforeEach
    void setUp() {
        task = TaskInstance.builder().id(UUID.randomUUID()).orgKey(ORG).workflowInstanceId(INSTANCE_ID)
                .taskDefinitionId(TASK).status(TaskInstanceStatus.ACTIVE).build();
        when(taskInstances.findByOrgKeyAndWorkflowInstanceIdAndTaskDefinitionId(ORG, INSTANCE_ID, TASK)).thenReturn(Optional.of(task));
        when(taskInstances.save(any(TaskInstance.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(workflowInstances.findByOrgKeyAndId(ORG, INSTANCE_ID))
                .thenReturn(Optional.of(WorkflowInstance.builder().id(INSTANCE_ID).orgKey(ORG).workflowId("wf").build()));
        ResolvedWorkflow workflow = mock(ResolvedWorkflow.class);
        when(workflow.findTask(TASK)).thenReturn(Optional.of(new ResolvedWorkflow.ResolvedTask(
                TaskUse.builder().taskDefinitionId(TASK).build(), TaskDefinition.builder().id(TASK).build())));
        when(workflow.findRole(any())).thenReturn(Optional.empty());
        when(resolveWorkflow.resolveByOrgKeyAndId(ORG, "wf")).thenReturn(workflow);
    }

    @Test
    void aHostThatChecksDefinitionRolesRefusesAUserWithoutTheRole() {
        requireRole("new-hire", null);

        assertThatThrownBy(() -> assignUseCase(membership(true, "hr-coordinator")).assign(ORG, INSTANCE_ID, TASK, "user-1"))
                .isInstanceOf(ValidationException.class);
        assertThat(assignUseCase(membership(true, "new-hire")).assign(ORG, INSTANCE_ID, TASK, "user-1").getAssignedTo()).isEqualTo("user-1");
    }

    @Test
    void anUnlinkedRoleIsNotCheckedUnlessTheHostAsksForIt() {
        requireRole("new-hire", null);

        assertThat(assignUseCase(membership(false, "nothing")).assign(ORG, INSTANCE_ID, TASK, "user-1").getAssignedTo()).isEqualTo("user-1");
    }

    @Test
    void aLinkedEntityRoleIsCheckedInsteadOfTheRoleId() {
        requireRole("new-hire", "staff");

        assertThatThrownBy(() -> assignUseCase(membership(true, "new-hire")).assign(ORG, INSTANCE_ID, TASK, "user-1"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void onlyAHolderOfTheRoleMayCompleteOrSkip() {
        requireRole("new-hire", null);
        TaskActorGuard guard = actorGuard(membership(true, "hr-coordinator"));

        assertThatThrownBy(() -> guard.requireMayComplete(ORG, INSTANCE_ID, TASK)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> guard.requireMaySkip(ORG, INSTANCE_ID, TASK)).isInstanceOf(ForbiddenException.class);
        assertThatNoException().isThrownBy(() -> actorGuard(membership(true, "new-hire")).requireMayComplete(ORG, INSTANCE_ID, TASK));
    }

    @Test
    void aTaskSomebodyElseHoldsIsNotFinishedEvenByAColleagueOfTheSameRole() {
        requireRole("new-hire", null);
        task.setAssignedTo("user-2");

        assertThatThrownBy(() -> actorGuard(membership(true, "new-hire")).requireMayComplete(ORG, INSTANCE_ID, TASK))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void theProcessOwnerMaySkipButNotCompleteSomebodyElsesTask() {
        requireRole("new-hire", null);
        task.setAssignedTo("user-2");
        TaskActorGuard guard = actorGuard(membership(true, "process-owner"));

        assertThatNoException().isThrownBy(() -> guard.requireMaySkip(ORG, INSTANCE_ID, TASK));
        assertThatThrownBy(() -> guard.requireMayComplete(ORG, INSTANCE_ID, TASK)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aHostThatChecksNoRolesPermitsAsBefore() {
        requireRole("new-hire", null);
        task.setAssignedTo("user-2");

        assertThatNoException().isThrownBy(() -> actorGuard(null).requireMayComplete(ORG, INSTANCE_ID, TASK));
    }

    private TaskActorGuard actorGuard(RoleMembershipPort port) {
        return new TaskActorGuard(workflowInstances, resolveWorkflow, taskInstances, provider(port), provider(principal));
    }

    private void requireRole(String roleId, String entityRoleId) {
        ResolvedWorkflow workflow = resolveWorkflow.resolveByOrgKeyAndId(ORG, "wf");
        when(workflow.findRole(any())).thenReturn(Optional.of(RoleDefinition.builder().orgKey(ORG).id(roleId).name(roleId).entityRoleId(entityRoleId).build()));
    }

    private static RoleMembershipPort membership(boolean checksDefinitionRoles, String heldRole) {
        return new RoleMembershipPort() {
            @Override
            public boolean isMember(String orgKey, String userId, String role) {
                return heldRole.equals(role);
            }

            @Override
            public boolean checksDefinitionRoles() {
                return checksDefinitionRoles;
            }
        };
    }

    @Test
    void aUserClaimingForThemselvesIsNamedFromTheirToken() {
        assertThat(assignUseCase((UserNamePort) null).assign(ORG, INSTANCE_ID, TASK, "user-1").getAssigneeName()).isEqualTo("Ada Lovelace");
    }

    @Test
    void theDirectoryNamesSomeoneElse() {
        UserNamePort directory = (orgKey, userId) -> Optional.of("Grace Hopper");

        assertThat(assignUseCase(directory).assign(ORG, INSTANCE_ID, TASK, "user-2").getAssigneeName()).isEqualTo("Grace Hopper");
    }

    @Test
    void someoneElseWithoutADirectoryIsLeftUnnamedRatherThanGivenTheCallersName() {
        assertThat(assignUseCase((UserNamePort) null).assign(ORG, INSTANCE_ID, TASK, "user-2").getAssigneeName()).isNull();
    }

    @Test
    void aCommentIsStampedWithTheCallerAndAppended() {
        AddTaskCommentUseCase useCase = new AddTaskCommentUseCase(taskInstances, provider(principal));

        useCase.addComment(ORG, INSTANCE_ID, TASK, CONTENT);
        TaskInstance commented = useCase.addComment(ORG, INSTANCE_ID, TASK, Map.of("type", "doc", "second", true));

        assertThat(commented.getComments()).hasSize(2);
        TaskComment first = commented.getComments().getFirst();
        assertThat(first.getAuthor()).isEqualTo("Ada Lovelace");
        assertThat(first.getAuthorId()).isEqualTo("user-1");
        assertThat(first.getCreatedAt()).isNotNull();
        assertThat(first.getContent()).isEqualTo(CONTENT);
    }

    @Test
    void aFinishedTaskTakesNoComment() {
        task.setStatus(TaskInstanceStatus.COMPLETED);
        AddTaskCommentUseCase useCase = new AddTaskCommentUseCase(taskInstances, provider(principal));

        assertThatThrownBy(() -> useCase.addComment(ORG, INSTANCE_ID, TASK, CONTENT)).isInstanceOf(ConflictException.class);
    }

    @Test
    void anEmptyCommentIsRefused() {
        AddTaskCommentUseCase useCase = new AddTaskCommentUseCase(taskInstances, provider(principal));

        assertThatThrownBy(() -> useCase.addComment(ORG, INSTANCE_ID, TASK, Map.of())).isInstanceOf(ValidationException.class);
    }

    @Test
    void aTaskStoredBeforeCommentsExistedReadsAsHavingNone() {
        task.setComments(null);

        assertThat(task.getComments()).isEmpty();
    }

    private AssignTaskUseCase assignUseCase(RoleMembershipPort port) {
        return new AssignTaskUseCase(workflowInstances, resolveWorkflow, taskInstances, provider(port), provider(null), provider(principal));
    }

    private AssignTaskUseCase assignUseCase(UserNamePort directory) {
        ObjectProvider<RoleMembershipPort> roles = provider(null);
        return new AssignTaskUseCase(workflowInstances, resolveWorkflow, taskInstances, roles, provider(directory), provider(principal));
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfUnique()).thenReturn(bean);
        when(provider.getIfAvailable()).thenReturn(bean);
        when(provider.getIfUnique(any())).thenAnswer(invocation -> bean != null ? bean
                : ((java.util.function.Supplier<T>) invocation.getArgument(0)).get());
        return provider;
    }
}
