package com.processpuzzle.event.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.event.domain.EventDefinition;
import com.processpuzzle.event.domain.EventDefinitionRepository;
import com.processpuzzle.event.domain.EventKind;
import com.processpuzzle.event.usecase.exception.EventDefinitionNotFoundException;
import com.processpuzzle.shared.event.CatalogEventKind;
import com.processpuzzle.shared.event.PlatformEventAction;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FindEventDefinition {

    private final EventDefinitionRepository repository;

    public FindEventDefinition(EventDefinitionRepository repository) {
        this.repository = repository;
    }

    /** A designer's question, about the draft or the released row. */
    public EventDefinition find(String orgKey, String id, Channel channel) {
        return repository.findByOrgKeyAndIdAndChannel(orgKey, id, channel)
                .orElseThrow(() -> new EventDefinitionNotFoundException(orgKey, id));
    }

    /**
     * The released definition, or empty when the organization released none of that id: what the running application
     * matches a thrown event against.
     */
    public Optional<EventDefinition> released(String orgKey, String id) {
        return id == null ? Optional.empty() : repository.findByOrgKeyAndIdAndChannel(orgKey, id, Channel.RELEASED);
    }

    /**
     * The released event of that id, described with exposed types only: what a consumer outside this module needs to
     * know about it, without reading the definition. Empty when the organization released none of that id.
     */
    public Optional<ReleasedEvent> releasedEvent(String orgKey, String id) {
        return released(orgKey, id).map(definition -> new ReleasedEvent(
                CatalogEventKind.valueOf(definition.getKind().name()),
                definition.getSubjectType(),
                definition.getParameters().stream()
                        .map(parameter -> new DeclaredParameter(parameter.getName(), parameter.getType(),
                                parameter.getEntityType(), parameter.isRequired()))
                        .toList()));
    }

    /**
     * The kind of the draft of that id. Asked by base-workflow while a designer saves a workflow, so about the drafts
     * the workflow is designed against.
     */
    public Optional<CatalogEventKind> kindOf(String orgKey, String id) {
        return id == null ? Optional.empty() : repository.findByOrgKeyAndIdAndChannel(orgKey, id, Channel.DRAFT)
                .map(definition -> CatalogEventKind.valueOf(definition.getKind().name()));
    }

    /**
     * The state change the definition's draft stands for, or empty when it is not a SYSTEM state-change event —
     * the draft, because that is what a workflow being released is checked against.
     */
    public Optional<EventStateChange> stateChangeOf(String orgKey, String id) {
        return id == null ? Optional.empty() : repository.findByOrgKeyAndIdAndChannel(orgKey, id, Channel.DRAFT)
                .filter(definition -> definition.getKind() == EventKind.SYSTEM)
                .filter(definition -> definition.getAction() == PlatformEventAction.STATE_CHANGED)
                .map(definition -> new EventStateChange(definition.getSubjectType(), definition.getState()));
    }

    /**
     * The parameters the definition of that id declares on {@code channel} — the draft for a workflow being released,
     * the released row for one that runs. Empty when there is no such definition.
     */
    public List<DeclaredParameter> parametersOf(String orgKey, String id, Channel channel) {
        return id == null ? List.of() : repository.findByOrgKeyAndIdAndChannel(orgKey, id, channel)
                .map(definition -> definition.getParameters().stream()
                        .map(parameter -> new DeclaredParameter(parameter.getName(), parameter.getType(),
                                parameter.getEntityType(), parameter.isRequired()))
                        .toList())
                .orElse(List.of());
    }

    /** Whether a draft of that id exists; see {@link #kindOf}. */
    public boolean exists(String orgKey, String id) {
        return id != null && repository.existsByOrgKeyAndIdAndChannel(orgKey, id, Channel.DRAFT);
    }

    public List<EventDefinition> findAll(String orgKey, Channel channel) {
        return repository.findByOrgKeyAndChannelOrderByIdAsc(orgKey, channel);
    }
}
