package com.processpuzzle.document.usecase;

import com.processpuzzle.document.domain.DocumentVisibility;
import java.util.List;
import java.util.Objects;

/**
 * Candidate metadata and translations, independent of serialization and server-owned identity.
 *
 * @param sharing creation only: store the document in the organization's common, readable by its members as this
 *                says; null keeps the document private to the organization. Ignored by every other use case.
 */
public record DocumentCommand(DocumentProperties properties, List<DocumentTranslationCommand> translations,
                              DocumentVisibility sharing) {

    public DocumentCommand {
        Objects.requireNonNull(properties, "properties");
        translations = translations == null ? List.of() : List.copyOf(translations);
    }

    public DocumentCommand(DocumentProperties properties, List<DocumentTranslationCommand> translations) {
        this(properties, translations, null);
    }
}
