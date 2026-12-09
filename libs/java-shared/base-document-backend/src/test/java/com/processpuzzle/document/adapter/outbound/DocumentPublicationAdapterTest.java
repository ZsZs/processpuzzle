package com.processpuzzle.document.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.document.domain.Document;
import com.processpuzzle.document.domain.DocumentRepository;
import com.processpuzzle.document.domain.DocumentVisibility;
import com.processpuzzle.document.usecase.port.DocumentStorageScope;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DocumentPublicationAdapterTest {

    private static final String COMMON = "sailrc-common";
    private static final String CLUB = "club-a";
    private static final String MEMBER = "club-b";
    private static final String ID = "22222222-2222-2222-2222-222222222222";

    private DocumentRepository repository;
    private DocumentStorageScope storageScope;
    private DocumentPublicationAdapter adapter;

    @BeforeEach
    void setUp() {
        repository = mock(DocumentRepository.class);
        storageScope = mock(DocumentStorageScope.class);
        adapter = new DocumentPublicationAdapter(repository, storageScope);
        when(storageScope.commonsOf(CLUB)).thenReturn(Set.of(COMMON));
        when(storageScope.commonsOf(MEMBER)).thenReturn(Set.of(COMMON));
    }

    @Test
    void aPublishedDocumentTheOrganizationHoldsIsPublished() {
        when(repository.findByOrgKeyAndId(CLUB, ID)).thenReturn(Optional.of(document(CLUB, null, DocumentVisibility.OWNER_ONLY, true)));

        assertThat(adapter.isPublished(CLUB, ID)).isTrue();
    }

    @Test
    void anUnpublishedDocumentIsNotPublished() {
        when(repository.findByOrgKeyAndId(CLUB, ID)).thenReturn(Optional.of(document(CLUB, null, DocumentVisibility.OWNER_ONLY, false)));

        assertThat(adapter.isPublished(CLUB, ID)).isFalse();
    }

    @Test
    void aPublicSharedDocumentIsPublishedToAMember() {
        when(repository.findByOrgKeyAndId(COMMON, ID)).thenReturn(Optional.of(document(COMMON, CLUB, DocumentVisibility.PUBLIC, true)));

        assertThat(adapter.isPublished(MEMBER, ID)).isTrue();
    }

    @Test
    void anOwnerOnlySharedDocumentIsNotPublishedToAMember() {
        when(repository.findByOrgKeyAndId(COMMON, ID)).thenReturn(Optional.of(document(COMMON, CLUB, DocumentVisibility.OWNER_ONLY, true)));

        assertThat(adapter.isPublished(MEMBER, ID)).isFalse();
    }

    @Test
    void theOwnerSeesItsOwnSharedDocumentWhateverItsVisibility() {
        when(repository.findByOrgKeyAndId(COMMON, ID)).thenReturn(Optional.of(document(COMMON, CLUB, DocumentVisibility.OWNER_ONLY, true)));

        assertThat(adapter.isPublished(CLUB, ID)).isTrue();
    }

    @Test
    void aDocumentOutsideTheCommonIsNotPublished() {
        when(repository.findByOrgKeyAndId(COMMON, ID)).thenReturn(Optional.of(document(COMMON, CLUB, DocumentVisibility.PUBLIC, true)));

        assertThat(adapter.isPublished("outsider", ID)).isFalse();
    }

    private static Document document(String storedUnder, String owner, DocumentVisibility visibility, boolean published) {
        Document document = new Document(storedUnder, ID, "notice-of-race", "Notice of race", "en", "club");
        if (owner != null) {
            document.shareWith(owner, visibility);
        }
        if (published) {
            document.markFirstPublication(Instant.parse("2026-01-02T03:04:05Z"));
        }
        return document;
    }
}
