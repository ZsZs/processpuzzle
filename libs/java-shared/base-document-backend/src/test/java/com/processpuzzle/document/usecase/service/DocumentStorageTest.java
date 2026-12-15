package com.processpuzzle.document.usecase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.domain.DocumentVisibility;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DocumentStorageTest {

    private static final String ID = "b7612768-9e43-4172-9520-64d266695cb0";

    private final DocumentRepository repository = mock(DocumentRepository.class);

    private DocumentStorage storage() {
        return new DocumentStorage(repository, orgKey -> Set.of("common"));
    }

    @Test
    void aDocumentTheOrganizationHoldsIsAddressedUnderItsOwnKey() {
        when(repository.existsByOrgKeyAndId("club", ID)).thenReturn(true);

        assertThat(storage().storageOrgKey("club", ID)).isEqualTo("club");
    }

    @Test
    void aDocumentTheOrganizationOwnsInTheCommonIsAddressedUnderTheCommon() {
        Document shared = new Document("common", ID, "notice", "Notice", "en", "club");
        shared.shareWith("club", DocumentVisibility.PUBLIC);
        when(repository.findByOrgKeyAndId("common", ID)).thenReturn(Optional.of(shared));

        assertThat(storage().storageOrgKey("club", ID)).isEqualTo("common");
    }

    @Test
    void aDocumentAnotherOrganizationOwnsIsNotReachedForWriting() {
        Document shared = new Document("common", ID, "notice", "Notice", "en", "other");
        shared.shareWith("other", DocumentVisibility.PUBLIC);
        when(repository.findByOrgKeyAndId("common", ID)).thenReturn(Optional.of(shared));

        assertThat(storage().storageOrgKey("club", ID)).isEqualTo("club");
    }

    @Test
    void anUnknownDocumentFallsBackToTheOwnKeySoItIsNotFound() {
        assertThat(storage().storageOrgKey("club", ID)).isEqualTo("club");
    }
}
