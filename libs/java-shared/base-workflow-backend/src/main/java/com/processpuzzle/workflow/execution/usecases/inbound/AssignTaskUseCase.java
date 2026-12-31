package com.processpuzzle.workflow.execution.usecases.inbound;

import com.processpuzzle.workflow.common.ConflictException;
import com.processpuzzle.workflow.common.NotFoundException;
import com.processpuzzle.workflow.common.ValidationException;
import com.processpuzzle.workflow.definition.domain.RoleDefinition;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolveWorkflowUseCase;
import com.processpuzzle.workflow.definition.usecases.inbound.ResolvedWorkflow;
import com.processpuzzle.workflow.execution.domain.WorkflowInstance;
import com.processpuzzle.workflow.execution.domain.WorkflowInstanceRepository;
import com.processpuzzle.workflow.execution.domain.TaskInstance;
import com.processpuzzle.workflow.execution.domain.TaskInstanceRepository;
import com.processpuzzle.workflow.execution.domain.TaskInstanceStatus;
import com.processpuzzle.workflow.execution.usecases.outbound.ActingUserPort;
import com.processpuzzle.workflow.execution.usecases.outbound.PermitAllRoleMembershipPort;
import com.processpuzzle.workflow.execution.usecases.outbound.RoleMembershipPort;
import com.processpuzzle.workflow.execution.usecases.outbound.UserNamePort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Assigns a user to an ACTIVE task. The role is the one this workflow pins for the task
 * ({@code TaskUse.performedBy}), not one of the several the shared task definition
 * merely permits. Membership of that role (its {@code entityRoleId}, or its own id where the port asks for that) is checked via {@link RoleMembershipPort}
 * (implemented by the host application — see that port's Javadoc) and rejected with a 400 (not
 * 403) per base-workflow-api.yaml's declared response codes for {@code assignTask}.
 *
 * <p>The port is resolved with {@link ObjectProvider#getIfUnique}, not
 * {@code @ConditionalOnMissingBean} — same reasoning as base-app-backend's
 * {@code OrganizationGuard}, which this class's constructor mirrors exactly.
 *
 * <p>The assignee's name is recorded beside the id ({@code assigneeName}), so no screen needs a user directory to
 * show who holds a task: from {@link UserNamePort} when the host provides one, else — for a user claiming a task
 * for themselves, the common case — from their own token. Assigning someone else without a port records no name.
 */
@Component
@Transactional
public class AssignTaskUseCase {

    private final WorkflowInstanceRepository workflowInstanceRepository;
    private final ResolveWorkflowUseCase resolveWorkflow;
    private final TaskInstanceRepository taskInstanceRepository;
    private final RoleMembershipPort roleMembershipPort;
    private final ObjectProvider<UserNamePort> userNames;
    private final ObjectProvider<ActingUserPort> actingUser;

    public AssignTaskUseCase(WorkflowInstanceRepository workflowInstanceRepository,
                              ResolveWorkflowUseCase resolveWorkflow,
                              TaskInstanceRepository taskInstanceRepository,
                              ObjectProvider<RoleMembershipPort> roleMembershipPortProvider,
                              ObjectProvider<UserNamePort> userNames,
                              ObjectProvider<ActingUserPort> actingUser) {
        this.workflowInstanceRepository = workflowInstanceRepository;
        this.resolveWorkflow = resolveWorkflow;
        this.taskInstanceRepository = taskInstanceRepository;
        this.roleMembershipPort = roleMembershipPortProvider.getIfUnique(PermitAllRoleMembershipPort::new);
        this.userNames = userNames;
        this.actingUser = actingUser;
    }

    public TaskInstance assign(String orgKey, UUID workflowInstanceId, String taskDefinitionId, String userId) {
        WorkflowInstance workflowInstance = workflowInstanceRepository.findByOrgKeyAndId(orgKey, workflowInstanceId)
                .orElseThrow(() -> new NotFoundException("No workflow instance with id '%s'".formatted(workflowInstanceId)));

        TaskInstance taskInstance = taskInstanceRepository
                .findByOrgKeyAndWorkflowInstanceIdAndTaskDefinitionId(orgKey, workflowInstanceId, taskDefinitionId)
                .orElseThrow(() -> new NotFoundException(
                        "No task '%s' in workflow instance '%s'".formatted(taskDefinitionId, workflowInstanceId)));

        if (taskInstance.getStatus() != TaskInstanceStatus.ACTIVE) {
            throw new ConflictException("Task '%s' is %s, not ACTIVE — cannot assign".formatted(taskDefinitionId, taskInstance.getStatus()));
        }

        ResolvedWorkflow definition =
                resolveWorkflow.resolveByOrgKeyAndId(orgKey, workflowInstance.getWorkflowId());
        var task = definition.findTask(taskDefinitionId)
                .orElseThrow(() -> new NotFoundException("Task definition '%s' no longer exists".formatted(taskDefinitionId)));
        var role = definition.findRole(task.performedBy()).orElse(null);

        String requiredRole = TaskActorGuard.requiredRoleOf(role, roleMembershipPort);
        if (requiredRole != null && !roleMembershipPort.isMember(orgKey, userId, requiredRole)) {
            throw new ValidationException(
                    "User '%s' does not hold role '%s' required for task '%s'".formatted(userId, role.getId(), taskDefinitionId));
        }

        taskInstance.setAssignedTo(userId);
        taskInstance.setAssigneeName(nameOf(orgKey, userId).orElse(null));
        return taskInstanceRepository.save(taskInstance);
    }

    /** See the class comment on where the name comes from. */
    private Optional<String> nameOf(String orgKey, String userId) {
        UserNamePort port = userNames.getIfUnique();
        Optional<String> fromDirectory = port == null ? Optional.empty() : port.displayNameOf(orgKey, userId).filter(name -> !name.isBlank());
        return fromDirectory.or(() -> Optional.ofNullable(actingUser.getIfUnique())
                .filter(caller -> caller.userId().filter(id -> Objects.equals(id, userId)).isPresent())
                .flatMap(ActingUserPort::displayName));
    }
}
