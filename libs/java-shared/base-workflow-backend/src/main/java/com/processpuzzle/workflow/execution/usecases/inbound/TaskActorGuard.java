package com.processpuzzle.workflow.execution.usecases.inbound;

import com.processpuzzle.workflow.common.ForbiddenException;
import com.processpuzzle.workflow.definition.domain.RoleDefinition;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolveWorkflowUseCase;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolvedWorkflow;
import com.processpuzzle.workflow.execution.domain.TaskInstance;
import com.processpuzzle.workflow.execution.domain.TaskInstanceRepository;
import com.processpuzzle.workflow.execution.domain.WorkflowInstance;
import com.processpuzzle.workflow.execution.domain.WorkflowInstanceRepository;
import com.processpuzzle.workflow.execution.usecases.outbound.ActingUserPort;
import com.processpuzzle.workflow.execution.usecases.outbound.PermitAllRoleMembershipPort;
import com.processpuzzle.workflow.execution.usecases.outbound.RoleMembershipPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * Whether the caller of a request may finish a task: they hold the task's role, and nobody else holds the task.
 *
 * <p>Asked at the inbound adapter rather than inside {@link CompleteTaskUseCase} and {@link SkipTaskUseCase}, so that a
 * completion the system drives itself, with no person behind it, is not asked for a role. It applies exactly where a
 * claim is checked: to a task whose role is linked to an entity role, or to any task of a host whose port
 * {@linkplain RoleMembershipPort#checksDefinitionRoles() checks definition roles}. Elsewhere everything stays permitted.
 *
 * <p>Skipping is a manager's override, so a holder of {@value #PROCESS_OWNER_ROLE} may also skip a task that is not theirs.
 *
 * <p>A task, run or definition that cannot be found is let through, for the use case to answer with its own error.
 */
@Component
@Transactional(readOnly = true)
public class TaskActorGuard {

    static final String PROCESS_OWNER_ROLE = "process-owner";

    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final ResolveWorkflowUseCase resolveWorkflow;
    private final TaskInstanceRepository taskInstanceRepository;
    private final RoleMembershipPort roleMembershipPort;
    private final ObjectProvider<ActingUserPort> actingUser;

    public TaskActorGuard(WorkflowInstanceRepository workflowInstanceRepository,
                          ResolveWorkflowUseCase resolveWorkflow,
                          TaskInstanceRepository taskInstanceRepository,
                          ObjectProvider<RoleMembershipPort> roleMembershipPortProvider,
                          ObjectProvider<ActingUserPort> actingUser) {
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.resolveWorkflow = resolveWorkflow;
        this.taskInstanceRepository = taskInstanceRepository;
        this.roleMembershipPort = roleMembershipPortProvider.getIfUnique(PermitAllRoleMembershipPort::new);
        this.actingUser = actingUser;
    }

    public void requireMayComplete(String orgKey, UUID workflowInstanceId, String taskDefinitionId) {
        require(orgKey, workflowInstanceId, taskDefinitionId, false);
    }

    public void requireMaySkip(String orgKey, UUID workflowInstanceId, String taskDefinitionId) {
        require(orgKey, workflowInstanceId, taskDefinitionId, true);
    }

    /** The role a user must hold for a task of {@code role}, or {@code null} when there is nothing to check. */
    static String requiredRoleOf(RoleDefinition role, RoleMembershipPort port) {
        if (role != null && role.getEntityRoleId() != null) {
            return role.getEntityRoleId();
        }
        return role != null && port.checksDefinitionRoles() ? role.getId() : null;
    }

    private void require(String orgKey, UUID workflowInstanceId, String taskDefinitionId, boolean skipping) {
        WorkflowInstance instance = workflowInstanceRepository.findByOrgKeyAndId(orgKey, workflowInstanceId).orElse(null);
        TaskInstance task = taskInstanceRepository
                .findByOrgKeyAndWorkflowInstanceIdAndTaskDefinitionId(orgKey, workflowInstanceId, taskDefinitionId)
                .orElse(null);
        if (instance == null || task == null) {
            return;
        }
        ResolvedWorkflow definition = resolveWorkflow.resolveByOrgKeyAndId(orgKey, instance.getWorkflowId());
        RoleDefinition role = definition.findTask(taskDefinitionId)
                .flatMap(resolved -> definition.findRole(resolved.performedBy()))
                .orElse(null);
        String requiredRole = requiredRoleOf(role, roleMembershipPort);
        // A task without a role still has a holder, in a host that checks roles at all.
        if (requiredRole == null && !roleMembershipPort.checksDefinitionRoles()) {
            return;
        }
        ActingUserPort caller = actingUser.getIfUnique();
        String userId = caller == null ? null : caller.userId().orElse(null);
        if (userId == null) {
            throw refused("Only a signed-in user may finish task '%s'".formatted(taskDefinitionId));
        }
        if (skipping && roleMembershipPort.checksDefinitionRoles() && roleMembershipPort.isMember(orgKey, userId, PROCESS_OWNER_ROLE)) {
            return;
        }
        if (requiredRole != null && !roleMembershipPort.isMember(orgKey, userId, requiredRole)) {
            throw refused("You do not hold role '%s' required for task '%s'".formatted(role.getId(), taskDefinitionId));
        }
        if (task.getAssignedTo() != null && !Objects.equals(task.getAssignedTo(), userId)) {
            throw refused("Task '%s' is held by somebody else".formatted(taskDefinitionId));
        }
    }

    private static ForbiddenException refused(String message) {
        return new ForbiddenException("workflow.taskRefused", message);
    }
}
