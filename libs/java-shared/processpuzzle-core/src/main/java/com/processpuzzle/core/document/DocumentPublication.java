package com.processpuzzle.core.document;

/**
 * Whether a document is published as an organization sees it: the answer a reference needs when a rule or a state
 * transition depends on the document a record points to (a race announced only with its notice of race published).
 *
 * <p>Lives here, not in base-document, so that base-state can ask without depending on base-document; the document
 * module implements it. A host without documents answers {@link #NONE}: nothing is published.
 */
@FunctionalInterface
public interface DocumentPublication {

    DocumentPublication NONE = (orgKey, documentId) -> false;

    /**
     * True when {@code documentId} is visible to {@code orgKey} and published: a document the organization holds, or one
     * shared with it (as a member of the common it is stored in, or as its owner) that is published.
     */
    boolean isPublished(String orgKey, String documentId);
}
