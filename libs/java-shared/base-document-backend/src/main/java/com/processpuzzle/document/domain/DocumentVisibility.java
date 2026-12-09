package com.processpuzzle.document.domain;

/**
 * Who may read a document beyond its owner, following the entity sharing policy (docs/document-sharing-design.md).
 *
 * <p>A shared document is stored under the key of the common it is shared in, with {@link Document#getOwnerOrgKey()}
 * recording the organization that wrote it. {@link #PUBLIC} lets every member of that common read it once it is
 * published; {@link #OWNER_ONLY} is the default, and keeps the document with its owner. {@code isPublic} is a separate
 * decision: anonymous read on the internet.
 */
public enum DocumentVisibility {
    OWNER_ONLY,
    PUBLIC
}
