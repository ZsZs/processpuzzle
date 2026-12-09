package com.processpuzzle.document.usecase;

import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.usecase.exception.DocumentNotFoundException;
import com.processpuzzle.document.usecase.port.DocumentStorageScope;
import com.processpuzzle.document.usecase.service.DocumentGuard;
import com.processpuzzle.document.usecase.service.DocumentTranslationAssembler;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The design-side read. Requesting the draft additionally requires an editor role — this is the
 * only authenticated path that can return unpublished content, so the check lives here rather than
 * being inferred from the caller.
 *
 * <p>A document the requester's organization does not hold may still be read when it is shared with the members of a
 * common the organization belongs to (docs/document-sharing-design.md): then only its published content comes back,
 * never a draft, and the states of its translations stay hidden.
 */
@Service
@Transactional(readOnly = true)
public class FindDocument {

    private final DocumentRepository repository;
    private final DocumentTranslationAssembler assembler;
    private final DocumentGuard guard;
    private final DocumentStorageScope storageScope;

    public FindDocument(DocumentRepository repository, DocumentTranslationAssembler assembler, DocumentGuard guard,
                        DocumentStorageScope storageScope) {
        this.repository = repository;
        this.assembler = assembler;
        this.guard = guard;
        this.storageScope = storageScope;
    }

    /**
     * @param locale the translation to return content for; the document's {@code sourceLocale} when null
     * @param draft  true to return editable content instead of the published snapshot
     */
    public DocumentDetails execute(String orgKey, String documentId, String locale, boolean draft) {
        Optional<Document> own = repository.findByOrgKeyAndId(orgKey, documentId);
        if (own.isEmpty()) {
            Document shared = sharedWithMembers(orgKey, documentId, draft)
                    .orElseThrow(() -> new DocumentNotFoundException(orgKey, documentId));
            return details(shared, locale, false, List.of());
        }

        Document document = own.get();
        if (draft) {
            guard.requireEditor(document);
        } else if (!guard.canRead(document)) {
            // 404 rather than 403: see DocumentAccessDeniedException for why a reader who may not
            // see a document is not told that it exists.
            throw new DocumentNotFoundException(orgKey, documentId);
        }
        return details(document, locale, draft, assembler.statesOf(document));
    }

    private DocumentDetails details(Document document, String locale, boolean draft, List<DocumentTranslationView> states) {
        String effectiveLocale = locale == null ? document.getSourceLocale() : locale;
        return new DocumentDetails(document,
                assembler.contentOf(document, effectiveLocale, draft).orElse(null),
                states);
    }

    /** A document of a common {@code orgKey} belongs to, shared with its members and published. Never a draft. */
    private Optional<Document> sharedWithMembers(String orgKey, String documentId, boolean draft) {
        if (draft) {
            return Optional.empty();
        }
        return storageScope.commonsOf(orgKey).stream()
                .map(common -> repository.findByOrgKeyAndId(common, documentId))
                .flatMap(Optional::stream)
                .filter(Document::isSharedWithMembers)
                .findFirst();
    }
}
