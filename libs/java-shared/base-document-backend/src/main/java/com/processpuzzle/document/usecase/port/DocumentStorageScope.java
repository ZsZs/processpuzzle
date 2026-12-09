package com.processpuzzle.document.usecase.port;

import java.util.Set;

/**
 * The commons a request for an organization may read shared documents from: the keys shared documents are stored under.
 *
 * <p>The document twin of {@code EntityObjectScope.storageOrgKey}: a member addresses its own key, and this port says
 * which common's documents it may also see. A host without commons answers nothing, and nothing is shared.
 */
@FunctionalInterface
public interface DocumentStorageScope {

    DocumentStorageScope NONE = orgKey -> Set.of();

    /** The commons {@code orgKey} is a member of, in a stable order; empty when it is a member of none. */
    Set<String> commonsOf(String orgKey);
}
