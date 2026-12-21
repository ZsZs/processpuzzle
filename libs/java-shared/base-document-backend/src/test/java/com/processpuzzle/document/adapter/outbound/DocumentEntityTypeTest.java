package com.processpuzzle.document.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.usecase.DocumentDetails;
import com.processpuzzle.document.usecase.FindDocument;
import com.processpuzzle.document.usecase.exception.DocumentNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentEntityTypeTest {

    private static final String ORG = "zszs";
    private static final UUID ID = UUID.fromString("b7612768-9e43-4172-9520-64d266695cb0");
    private final FindDocument findDocument = mock(FindDocument.class);
    private final DocumentEntityType entityType = new DocumentEntityType(findDocument);

    @Test
    void theHostServesDocumentAsAnEntityTypeADefinitionCanRefer() {
        assertThat(entityType.names()).containsExactly("Document");
    }

    @Test
    void exposesTheTitleAndPublicationStatusOfAVisibleDocumentForAReferenceSnapshot() {
        Document document = new Document(ORG, ID.toString(), "notice-of-race", "Notice of Race", "en", "race-admin");
        when(findDocument.execute(ORG, ID.toString(), null, false)).thenReturn(new DocumentDetails(document, null, List.of()));

        assertThat(entityType.findVisiblePayload(ORG, DocumentEntityType.NAME, ID))
            .contains(Map.of("title", "Notice of Race", "published", false));
        verify(findDocument).execute(ORG, ID.toString(), null, false);
    }

    @Test
    void exposesPublishedDocumentsAsPublishedForAReferenceSnapshot() {
        Document document = mock(Document.class);
        when(document.getTitle()).thenReturn("Notice of Race");
        when(document.isPublished()).thenReturn(true);
        when(findDocument.execute(ORG, ID.toString(), null, false)).thenReturn(new DocumentDetails(document, null, List.of()));

        assertThat(entityType.findVisiblePayload(ORG, DocumentEntityType.NAME, ID))
            .contains(Map.of("title", "Notice of Race", "published", true));
        verify(findDocument).execute(ORG, ID.toString(), null, false);
    }

    @Test
    void doesNotExposeADocumentTheRequesterCannotRead() {
        when(findDocument.execute(ORG, ID.toString(), null, false)).thenThrow(new DocumentNotFoundException(ORG, ID.toString()));

        assertThat(entityType.findVisiblePayload(ORG, DocumentEntityType.NAME, ID)).isEmpty();
    }

    @Test
    void doesNotResolveAnotherHostEntityType() {
        assertThat(entityType.findVisiblePayload(ORG, "OtherHostType", ID)).isEmpty();
        verifyNoInteractions(findDocument);
    }
}
