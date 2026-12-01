package com.processpuzzle.baseentity.definition.usecases.inbound;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionStatus;
import com.processpuzzle.baseentity.definition.domain.SharedTypes;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class FindAllEntityDefinitionsUseCase {

    private final EntityDefinitionRepository repository;
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    @Transactional(readOnly = true)
    public Page<BaseEntityDefinition> findAll(String orgKey, Channel channel, EntityDefinitionStatus status, Boolean isEmbedded,
                                              Pageable pageable) {
        Specification<BaseEntityDefinition> specification = (root, query, cb) ->
            cb.and(cb.equal(root.get("orgKey"), orgKey), cb.equal(root.get("channel"), channel));
        // A member also sees the types its commons share, as released: it reads them but never drafts them. One common for
        // each starter it installed that has one.
        Set<String> commons = SharedTypes.commonsOf(dataSpaces, orgKey);
        if (!commons.isEmpty()) {
            // An embedded component of a shared type has no sharing policy of its own, but the frontend needs its definition
            // to render the parent's embedded list, so it is listed as released with the parent it lives in.
            Set<String> components = sharedComponentCodes(commons);
            specification = specification.or((root, query, cb) -> cb.and(
                root.get("orgKey").in(commons), cb.equal(root.get("channel"), Channel.RELEASED),
                components.isEmpty()
                    ? cb.isNotNull(root.get("sharingWrite"))
                    : cb.or(cb.isNotNull(root.get("sharingWrite")), root.get("code").in(components))));
        }
        if (status != null) {
            specification = specification.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (isEmbedded != null) {
            specification = specification.and((root, query, cb) -> cb.equal(root.get("isEmbedded"), isEmbedded));
        }
        return repository.findAll(specification, pageable);
    }

    /** The codes of the embedded components, released by the commons, whose shared parent gives them their sharing. */
    private Set<String> sharedComponentCodes(Set<String> commons) {
        return repository.findAll((root, query, cb) -> cb.and(
                root.get("orgKey").in(commons), cb.equal(root.get("channel"), Channel.RELEASED), cb.isTrue(root.get("isEmbedded"))))
            .stream()
            .filter(definition -> SharedTypes.sharingOf(repository, definition).isPresent())
            .map(BaseEntityDefinition::getCode)
            .collect(Collectors.toSet());
    }
}
