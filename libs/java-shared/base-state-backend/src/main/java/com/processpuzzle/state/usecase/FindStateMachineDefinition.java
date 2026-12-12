package com.processpuzzle.state.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import com.processpuzzle.state.usecase.exception.StateMachineNotFoundException;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FindStateMachineDefinition {

    private final StateMachineDefinitionRepository repository;
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    /** For a caller, or a test, that has no data-space directory: only the organization's own machines are found. */
    public FindStateMachineDefinition(StateMachineDefinitionRepository repository) {
        this(repository, null);
    }

    @Autowired
    public FindStateMachineDefinition(StateMachineDefinitionRepository repository, ObjectProvider<DataSpaceDirectory> dataSpaces) {
        this.repository = repository;
        this.dataSpaces = dataSpaces;
    }

    /** @throws StateMachineNotFoundException when the entity type has no machine in that channel */
    public StateMachineDefinition execute(String orgKey, String entityName, Channel channel) {
        return find(orgKey, entityName, channel).orElseThrow(() -> new StateMachineNotFoundException(orgKey, entityName));
    }

    /**
     * The machine, or nothing when the entity type has none — for a caller to whom that is an answer, not an error.
     *
     * <p>Such a caller must ask this rather than catch {@link #execute}'s exception: this class is transactional, and
     * an exception leaving it marks the caller's transaction rollback-only even when the caller catches it. Saving an
     * object of a type no state machine governs then fails at commit with an {@code UnexpectedRollbackException}.
     */
    public Optional<StateMachineDefinition> find(String orgKey, String entityName, Channel channel) {
        Optional<StateMachineDefinition> own = repository.findByOrgKeyAndEntityNameAndChannel(orgKey, entityName, channel);
        if (own.isPresent() || dataSpaces == null) {
            return own;
        }
        DataSpaceDirectory directory = dataSpaces.getIfAvailable();
        if (directory == null) {
            return Optional.empty();
        }
        // A shared entity type is defined in its common, and so is its machine. A member cannot draft a shared type, so
        // the common's released machine is the one a member's record is governed by, same as the shared definition.
        return directory.commonsOf(orgKey).stream()
            .map(common -> repository.findByOrgKeyAndEntityNameAndChannel(common, entityName, Channel.RELEASED))
            .flatMap(Optional::stream)
            .findFirst();
    }
}
