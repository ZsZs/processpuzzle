package com.processpuzzle.document.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class DocumentSharingTest {

    private static Document notice() {
        return new Document("sailrc-common", "44444444-4444-4444-4444-444444444444", "notice-of-race", "Notice of race", "en", "club-a");
    }

    @Test
    void aDocumentIsOwnerOnlyUntilItIsShared() {
        Document document = notice();

        assertThat(document.getSharingVisibility()).isEqualTo(DocumentVisibility.OWNER_ONLY);
        assertThat(document.getOwnerOrgKey()).isNull();
        assertThat(document.isSharedWithMembers()).isFalse();
    }

    @Test
    void sharingWithoutAVisibilityKeepsItOwnerOnly() {
        Document document = notice();

        document.shareWith("club-a", null);

        assertThat(document.getOwnerOrgKey()).isEqualTo("club-a");
        assertThat(document.getSharingVisibility()).isEqualTo(DocumentVisibility.OWNER_ONLY);
    }

    @Test
    void aPublicDocumentIsSharedWithMembersOnceItIsPublished() {
        Document document = notice();
        document.shareWith("club-a", DocumentVisibility.PUBLIC);

        assertThat(document.isSharedWithMembers()).isFalse();

        document.markFirstPublication(Instant.parse("2026-01-02T03:04:05Z"));

        assertThat(document.isSharedWithMembers()).isTrue();
    }

    @Test
    void membershipIsCheckedAgainstTheOwnerOfASharedDocumentNotTheCommon() {
        Document document = notice();
        assertThat(document.accessOrgKey()).isEqualTo(document.getOrgKey());
        assertThat(document.isShared()).isFalse();

        document.shareWith("club-a", DocumentVisibility.OWNER_ONLY);

        assertThat(document.isShared()).isTrue();
        assertThat(document.accessOrgKey()).isEqualTo("club-a");
    }
}
