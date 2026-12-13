package com.processpuzzle.rule.usecase;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.rsql.RsqlSpecificationBuilder;
import com.processpuzzle.core.rsql.SortParser;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.rule.domain.RuleDefinition;
import com.processpuzzle.rule.domain.RuleDefinitionRepository;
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
public class FindAllRules {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_SIZE = 20;

    private final RuleDefinitionRepository repository;
    private final RsqlSpecificationBuilder<RuleDefinition> rsqlBuilder = new RsqlSpecificationBuilder<>();
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    /** For a caller, or a test, that has no data-space directory: only the organization's own rules are listed. */
    public FindAllRules(RuleDefinitionRepository repository) {
        this(repository, null);
    }

    @Autowired
    public FindAllRules(RuleDefinitionRepository repository, ObjectProvider<DataSpaceDirectory> dataSpaces) {
        this.repository = repository;
        this.dataSpaces = dataSpaces;
    }

    /**
     * The organization and its released commons are always the scope of the query. RSQL permits a top-level {@code OR},
     * which must not escape that scope to return rules from unrelated organizations.
     */
    public Page<RuleDefinition> execute(String orgKey, Channel channel, String context, String where,
                                        String order, Integer page, Integer size) {
        Specification<RuleDefinition> spec = orgKeySpec(visibleOrgKeys(orgKey, channel));
        spec = spec.and((root, query, cb) -> cb.equal(root.get("channel"), channel));
        Specification<RuleDefinition> contextSpec = contextSpec(context);
        if (contextSpec != null) {
            spec = spec.and(contextSpec);
        }
        Specification<RuleDefinition> whereSpec = rsqlBuilder.build(where);
        if (whereSpec != null) {
            spec = spec.and(whereSpec);
        }
        Sort sort = SortParser.parse(order);
        Pageable pageable = PageRequest.of(page != null ? page : DEFAULT_PAGE, size != null ? size : DEFAULT_SIZE, sort);
        return repository.findAll(spec, pageable);
    }

    /** Shared rules are released in their common and never expose its draft through a member's listing. */
    private Set<String> visibleOrgKeys(String orgKey, Channel channel) {
        Set<String> orgKeys = new LinkedHashSet<>();
        orgKeys.add(orgKey);
        if (channel == Channel.RELEASED && dataSpaces != null) {
            DataSpaceDirectory directory = dataSpaces.getIfAvailable();
            if (directory != null) {
                orgKeys.addAll(directory.commonsOf(orgKey));
            }
        }
        return orgKeys;
    }

    private static Specification<RuleDefinition> orgKeySpec(Set<String> orgKeys) {
        return (root, query, cb) -> root.get("orgKey").in(orgKeys);
    }

    private static Specification<RuleDefinition> contextSpec(String context) {
        if (context == null) {
            return null;
        }
        return (root, query, cb) -> cb.equal(root.get("context"), context);
    }
}
