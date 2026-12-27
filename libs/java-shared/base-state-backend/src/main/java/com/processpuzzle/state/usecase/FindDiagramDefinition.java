package com.processpuzzle.state.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.state.domain.DiagramDefinition;
import com.processpuzzle.state.domain.DiagramDefinitionRepository;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import com.processpuzzle.state.usecase.exception.DiagramDefinitionNotFoundException;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the diagram layout of one entity type's state machine.
 *
 * <p>Throws rather than answering an empty layout when nothing has been arranged yet: the modeler
 * acts on the difference — it falls back to an automatic layout — so "never arranged" has to stay
 * distinguishable from "arranged, then emptied". This is the opposite call from
 * {@code StateTranslationEndpoint}'s, where the loader cannot act on the difference and an
 * unseeded bundle is therefore a {@code 200} with an empty object.
 *
 * <p>A released read of a machine the organization does not define takes the released layout of the common that defines
 * it, the same way {@link FindStateMachineDefinition#find} takes the machine itself — so an instance is drawn with the
 * definition's arrangement, not an automatic one.
 */
@Service
@Transactional(readOnly = true)
public class FindDiagramDefinition {

    private final DiagramDefinitionRepository repository;
    private final StateMachineDefinitionRepository machines;
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    /** For a caller, or a test, that has neither machines nor a data-space directory: only the organization's own layouts are found. */
    public FindDiagramDefinition(DiagramDefinitionRepository repository) {
        this(repository, null, null);
    }

    @Autowired
    public FindDiagramDefinition(
            DiagramDefinitionRepository repository,
            StateMachineDefinitionRepository machines,
            ObjectProvider<DataSpaceDirectory> dataSpaces) {
        this.repository = repository;
        this.machines = machines;
        this.dataSpaces = dataSpaces;
    }

    public DiagramDefinition execute(String orgKey, String entityName, Channel channel) {
        return find(orgKey, entityName, channel).orElseThrow(() -> new DiagramDefinitionNotFoundException(orgKey, entityName));
    }

    private Optional<DiagramDefinition> find(String orgKey, String entityName, Channel channel) {
        Optional<DiagramDefinition> own = repository.findByOrgKeyAndEntityNameAndChannel(orgKey, entityName, channel);
        if (own.isPresent() || channel != Channel.RELEASED || machines == null || dataSpaces == null) {
            return own;
        }
        if (machines.existsByOrgKeyAndEntityNameAndChannel(orgKey, entityName, channel)) {
            return own;
        }
        DataSpaceDirectory directory = dataSpaces.getIfAvailable();
        if (directory == null) {
            return Optional.empty();
        }
        return directory.commonsOf(orgKey).stream()
            .map(common -> repository.findByOrgKeyAndEntityNameAndChannel(common, entityName, Channel.RELEASED))
            .flatMap(Optional::stream)
            .findFirst();
    }
}
