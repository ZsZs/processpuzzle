package com.processpuzzle.core.definition;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Entity type names a module of the host serves itself, with no organization defining them: a document, whose editor and
 * storage are base-document's. A definition may refer to one (a notice of race that points at a document), and a release
 * must not count that reference as unresolved.
 *
 * <p>Lives here, not in base-entity, so that a module can name its types without base-entity depending on it; the module
 * implements it. A host with none of these modules has no implementation, and every name must be defined by an organization.
 */
@FunctionalInterface
public interface HostEntityTypes {

    /** The names the host resolves a reference to, as a definition writes them in {@code linkedEntityType}. */
    Set<String> names();

    /** A visible host record's payload for a reference snapshot, or empty when this host cannot expose it. */
    default Optional<Map<String, Object>> findVisiblePayload(String orgKey, String entityType, UUID id) {
        return Optional.empty();
    }
}
