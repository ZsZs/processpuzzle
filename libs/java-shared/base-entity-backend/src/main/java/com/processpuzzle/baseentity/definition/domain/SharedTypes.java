package com.processpuzzle.baseentity.definition.domain;

import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import java.util.HashSet;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import com.processpuzzle.core.definition.Channel;
import java.util.Collection;
import java.util.Set;

/** Which commons an organization reads shared types from, for the code that has the directory only as an optional bean. */
public final class SharedTypes {

    private SharedTypes() {
    }

    /** The commons {@code orgKey} is a member of; empty without a directory, and for an organization without a common. */
    public static Set<String> commonsOf(ObjectProvider<DataSpaceDirectory> dataSpaces, String orgKey) {
        DataSpaceDirectory directory = dataSpaces.getIfAvailable();
        return directory == null ? Set.of() : directory.commonsOf(orgKey);
    }

    /**
     * The released shared definition of {@code code} in the first of {@code commons} that has one. A code is shared by at
     * most one common — the keys of two starters never meet — so which comes first does not matter.
     */
    public static Optional<BaseEntityDefinition> sharedIn(EntityDefinitionRepository repository, Collection<String> commons, String code) {
        return commons.stream()
            .map(common -> repository.findByOrgKeyAndCodeAndChannel(common, code, Channel.RELEASED).filter(BaseEntityDefinition::isShared))
            .flatMap(Optional::stream)
            .findFirst();
    }

    /**
     * The released definition of {@code code} in the first of {@code commons} that shares it, either as a shared type or as
     * an embedded component of one. A component cannot carry a sharing policy of its own — it lives in its parent's record —
     * so it is found through its parent, see {@link #sharingOf}.
     */
    public static Optional<BaseEntityDefinition> sharedOrComponentIn(EntityDefinitionRepository repository, Collection<String> commons, String code) {
        Optional<BaseEntityDefinition> shared = sharedIn(repository, commons, code);
        if (shared.isPresent()) {
            return shared;
        }
        return commons.stream()
            .map(common -> repository.findByOrgKeyAndCodeAndChannel(common, code, Channel.RELEASED))
            .flatMap(Optional::stream)
            .filter(definition -> sharingOf(repository, definition).isPresent())
            .findFirst();
    }

    /**
     * The shared definition whose sharing policy governs {@code definition}: the definition itself when it is shared, else
     * the nearest shared ancestor of an embedded component. Empty for a type that is shared with nobody.
     */
    public static Optional<BaseEntityDefinition> sharingOf(EntityDefinitionRepository repository, BaseEntityDefinition definition) {
        return sharingOf(repository, definition, new HashSet<>());
    }

    private static Optional<BaseEntityDefinition> sharingOf(EntityDefinitionRepository repository, BaseEntityDefinition definition, Set<String> visited) {
        if (definition.isShared()) {
            return Optional.of(definition);
        }
        if (!definition.isComponent() || !visited.add(definition.getCode())) {
            return Optional.empty();
        }
        return definition.getComponentParents().stream()
            .map(parent -> repository.findByOrgKeyAndCodeAndChannel(definition.getOrgKey(), parent, Channel.RELEASED))
            .flatMap(Optional::stream)
            .map(parent -> sharingOf(repository, parent, visited))
            .flatMap(Optional::stream)
            .findFirst();
    }
}
