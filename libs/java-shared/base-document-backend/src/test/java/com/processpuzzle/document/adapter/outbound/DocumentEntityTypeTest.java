package com.processpuzzle.document.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DocumentEntityTypeTest {

    @Test
    void theHostServesDocumentAsAnEntityTypeADefinitionCanRefer() {
        assertThat(new DocumentEntityType().names()).containsExactly("Document");
    }
}
