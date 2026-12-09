package com.processpuzzle.document.adapter.outbound;

import com.processpuzzle.core.document.DocumentPublication;
import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.domain.DocumentVisibility;
import com.processpuzzle.document.usecase.port.DocumentStorageScope;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Answers {@link DocumentPublication} from the document repository and the storage scope. The same visibility FindDocument
 * applies to a read: a document the organization holds, or one shared with it that is published, where a member sees it
 * only when it is {@link DocumentVisibility#PUBLIC} and its owner always does.
 */
@Component
public class DocumentPublicationAdapter implements DocumentPublication {

    private final DocumentRepository repository;
    private final DocumentStorageScope storageScope;

    public DocumentPublicationAdapter(DocumentRepository repository, DocumentStorageScope storageScope) {
        this.repository = repository;
        this.storageScope = storageScope;
    }

    @Override
    public boolean isPublished(String orgKey, String documentId) {
        Optional<Document> own = repository.findByOrgKeyAndId(orgKey, documentId);
        if (own.isPresent()) {
            return own.get().isPublished();
        }
        return storageScope.commonsOf(orgKey).stream()
                .map(common -> repository.findByOrgKeyAndId(common, documentId))
                .flatMap(Optional::stream)
                .anyMatch(document -> document.isPublished()
                        && (document.getSharingVisibility() == DocumentVisibility.PUBLIC || orgKey.equals(document.getOwnerOrgKey())));
    }
}
