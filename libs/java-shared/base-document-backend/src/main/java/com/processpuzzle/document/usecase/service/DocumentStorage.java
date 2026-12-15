package com.processpuzzle.document.usecase.service;

import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.usecase.port.DocumentStorageScope;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Where a document is stored, as an organization addresses it: under its own key, or, for a document it owns in a
 * common, under the key of that common (docs/shared-data-commons-concept).
 *
 * <p>The document twin of the entity storage-key resolution. A request names the organization and the document id;
 * the use cases look the document up by the key this answers, so an owner reaches its shared document with the same
 * calls as a private one. Anything the organization neither holds nor owns resolves to its own key and so is not
 * found, exactly as before.
 */
@Component
public class DocumentStorage {

    private final DocumentRepository repository;
    private final DocumentStorageScope storageScope;

    public DocumentStorage(DocumentRepository repository, DocumentStorageScope storageScope) {
        this.repository = repository;
        this.storageScope = storageScope;
    }

    /** The key {@code documentId} is stored under for {@code orgKey}: its own, or the common of a document it owns. */
    public String storageOrgKey(String orgKey, String documentId) {
        if (repository.existsByOrgKeyAndId(orgKey, documentId)) {
            return orgKey;
        }
        return storageScope.commonsOf(orgKey).stream()
                .filter(common -> repository.findByOrgKeyAndId(common, documentId)
                        .filter(document -> orgKey.equals(document.getOwnerOrgKey()))
                        .isPresent())
                .findFirst()
                .orElse(orgKey);
    }

    /**
     * The common a new shared document of {@code orgKey} is stored in.
     *
     * @throws IllegalArgumentException when the organization is a member of no common, or of several: the request
     *                                  does not say which one, so none is guessed
     */
    public String commonForNewDocument(String orgKey) {
        Set<String> commons = storageScope.commonsOf(orgKey);
        if (commons.size() != 1) {
            throw new IllegalArgumentException(commons.isEmpty()
                    ? "Organization '%s' is a member of no common, so it has nowhere to share a document".formatted(orgKey)
                    : "Organization '%s' is a member of several commons; sharing a document needs exactly one".formatted(orgKey));
        }
        return commons.iterator().next();
    }
}
