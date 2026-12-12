package com.processpuzzle.state.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.rsql.RsqlSpecificationBuilder;
import com.processpuzzle.core.rsql.SortParser;
import com.processpuzzle.state.domain.StateMachineDefinition;
import com.processpuzzle.state.domain.StateMachineDefinitionRepository;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FindAllStateMachineDefinitions {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;

    private final StateMachineDefinitionRepository repository;
    private final RsqlSpecificationBuilder<StateMachineDefinition> rsqlBuilder = new RsqlSpecificationBuilder<>();

    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    /** For a caller, or a test, that has no data-space directory: only the organization's own machines are listed. */
    public FindAllStateMachineDefinitions(StateMachineDefinitionRepository repository) {
        this(repository, null);
    }

    @Autowired
    public FindAllStateMachineDefinitions(StateMachineDefinitionRepository repository, ObjectProvider<DataSpaceDirectory> dataSpaces) {
        this.repository = repository;
        this.dataSpaces = dataSpaces;
    }

    /**
     * The tenant specification is ANDed <em>first</em> and is never optional — same discipline as
     * {@code FindAllRules}, for the same reason: RSQL permits a top-level {@code OR}, which would
     * otherwise escape the filter and return other organizations' definitions.
     */
    public Page<StateMachineDefinition> execute(String orgKey, Channel channel, String where, String order, Integer page,
                                          Integer size) {
        Specification<StateMachineDefinition> spec = orgKeySpec(visibleOrgKeys(orgKey, channel));
        spec = spec.and((root, query, cb) -> cb.equal(root.get("channel"), channel));
        Specification<StateMachineDefinition> whereSpec = rsqlBuilder.build(where);
        if (whereSpec != null) {
            spec = spec.and(whereSpec);
        }
        Sort sort = SortParser.parse(order);
        Pageable pageable = PageRequest.of(page != null ? page : DEFAULT_PAGE, size != null ? size : DEFAULT_SIZE, sort);
        return repository.findAll(spec, pageable);
    }

    /**
     * The organization, and for the released channel the commons it belongs to: a shared entity type is defined in its
     * common together with its machine, and a member's forms need it listed, as {@link FindStateMachineDefinition} finds it.
     */
    private Set<String> visibleOrgKeys(String orgKey, Channel channel) {
        Set<String> keys = new LinkedHashSet<>();
        keys.add(orgKey);
        DataSpaceDirectory directory = channel == Channel.RELEASED && dataSpaces != null ? dataSpaces.getIfAvailable() : null;
        if (directory != null) {
            keys.addAll(directory.commonsOf(orgKey));
        }
        return keys;
    }

    private static Specification<StateMachineDefinition> orgKeySpec(Set<String> orgKeys) {
        return (root, query, cb) -> root.get("orgKey").in(orgKeys);
    }
}
