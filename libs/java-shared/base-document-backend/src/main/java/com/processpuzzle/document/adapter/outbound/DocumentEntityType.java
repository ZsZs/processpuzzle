package com.processpuzzle.document.adapter.outbound;

import com.processpuzzle.core.definition.HostEntityTypes;
import com.processpuzzle.document.usecase.FindDocument;
import com.processpuzzle.document.usecase.exception.DocumentNotFoundException;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Declares {@code Document} as an entity type the host serves, so a definition can refer to a document
 * ({@code linkedEntityType: Document}) and a release resolves the reference although no organization defines it.
 */
@Component
public class DocumentEntityType implements HostEntityTypes {

    public static final String NAME = "Document";
    private final FindDocument findDocument;

    public DocumentEntityType(FindDocument findDocument) {
        this.findDocument = findDocument;
    }

    @Override
    public Set<String> names() {
        return Set.of(NAME);
    }

    @Override
    public Optional<Map<String, Object>> findVisiblePayload(String orgKey, String entityType, UUID id) {
        if (!NAME.equals(entityType)) {
            return Optional.empty();
        }
        try {
            var document = findDocument.execute(orgKey, id.toString(), null, false).document();
            return Optional.of(Map.of("title", document.getTitle(), "published", document.isPublished()));
        } catch (DocumentNotFoundException notVisible) {
            return Optional.empty();
        }
    }
}
