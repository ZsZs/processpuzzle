package com.processpuzzle.state.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.document.DocumentPublication;
import com.processpuzzle.state.usecase.port.EntityObjectSnapshot;
import com.processpuzzle.state.usecase.port.GuardResult;
import com.processpuzzle.state.usecase.port.TransitionContext;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentPublishedGuardTest {

    private static final String ORG = "club-b";
    private static final String NOTICE = "33333333-3333-3333-3333-333333333333";
    private static final UUID OBJECT_ID = UUID.randomUUID();
    private static final Map<String, Object> ATTR = Map.of(DocumentPublishedGuard.ATTRIBUTE_PARAM, "noticeOfRace");

    private final DocumentPublication documents = mock(DocumentPublication.class);
    private final DocumentPublishedGuard guard = new DocumentPublishedGuard(documents);

    @Test
    void allowsTheTransitionWhenTheReferencedDocumentIsPublished() {
        when(documents.isPublished(ORG, NOTICE)).thenReturn(true);

        GuardResult result = guard.evaluate(contextWith(ATTR, Map.of("noticeOfRace", NOTICE)));

        assertThat(result.isAllowed()).isTrue();
    }

    @Test
    void rejectsWhenTheReferencedDocumentIsNotPublished() {
        when(documents.isPublished(ORG, NOTICE)).thenReturn(false);

        GuardResult result = guard.evaluate(contextWith(ATTR, Map.of("noticeOfRace", NOTICE)));

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.reason()).contains("noticeOfRace");
    }

    @Test
    void rejectsWhenTheRecordNamesNoDocument() {
        assertThat(guard.evaluate(contextWith(ATTR, Map.of())).isAllowed()).isFalse();
        assertThat(guard.evaluate(contextWith(ATTR, Map.of("noticeOfRace", " "))).isAllowed()).isFalse();
        verifyNoInteractions(documents);
    }

    @Test
    void rejectsWhenNoAttributeIsNamed() {
        assertThat(guard.evaluate(contextWith(Map.of(), Map.of("noticeOfRace", NOTICE))).isAllowed()).isFalse();
        assertThat(guard.evaluate(contextWith(null, Map.of("noticeOfRace", NOTICE))).reason())
                .contains(DocumentPublishedGuard.ATTRIBUTE_PARAM);
        verifyNoInteractions(documents);
    }

    @Test
    void allowsNothingWithoutADocumentEngine() {
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<DocumentPublication> none =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(none.getIfUnique(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation ->
                ((java.util.function.Supplier<?>) invocation.getArgument(0)).get());

        DocumentPublishedGuard unwired = new DocumentPublishedGuard(none);

        assertThat(unwired.evaluate(contextWith(ATTR, Map.of("noticeOfRace", NOTICE))).isAllowed()).isFalse();
    }

    private static TransitionContext contextWith(Map<String, Object> guardParams, Map<String, Object> payload) {
        return new TransitionContext(ORG, OBJECT_ID, "sailrc-race", null, null,
                new EntityObjectSnapshot(OBJECT_ID, 1L, payload), guardParams, Map.of());
    }
}
