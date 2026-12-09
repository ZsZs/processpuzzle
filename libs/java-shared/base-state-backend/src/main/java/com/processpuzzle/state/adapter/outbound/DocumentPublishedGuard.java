package com.processpuzzle.state.adapter.outbound;

import com.processpuzzle.core.document.DocumentPublication;
import com.processpuzzle.state.usecase.port.GuardResult;
import com.processpuzzle.state.usecase.port.TransitionContext;
import com.processpuzzle.state.usecase.port.TransitionGuard;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * A transition that needs a document its record points to to be published: a transition names it as {@code
 * {beanName: documentPublished, params: {attribute: <reference attribute>}}}. The transition may fire only when the
 * document the attribute names is published as the requesting organization sees it (see {@link DocumentPublication}).
 *
 * <p>The reference is read from the record's own payload, so the check is on the document as it is now, not as it was
 * when the record was saved. A guard naming no {@code attribute} rejects, for the same reason {@link RuleTransitionGuard}
 * rejects a guard with no context.
 */
@Component(DocumentPublishedGuard.BEAN_NAME)
public class DocumentPublishedGuard implements TransitionGuard {

    public static final String BEAN_NAME = "documentPublished";
    public static final String ATTRIBUTE_PARAM = "attribute";

    private final DocumentPublication documents;

    @Autowired
    public DocumentPublishedGuard(ObjectProvider<DocumentPublication> documentsProvider) {
        this(documentsProvider.getIfUnique(() -> DocumentPublication.NONE));
    }

    DocumentPublishedGuard(DocumentPublication documents) {
        this.documents = documents;
    }

    @Override
    public GuardResult evaluate(TransitionContext context) {
        Object attribute = context.guardParams() == null ? null : context.guardParams().get(ATTRIBUTE_PARAM);
        if (attribute == null || attribute.toString().isBlank()) {
            return GuardResult.rejected("%s on this transition names no '%s' parameter".formatted(BEAN_NAME, ATTRIBUTE_PARAM));
        }
        String name = attribute.toString();
        Map<String, Object> payload = context.entityObject() == null ? Map.of() : context.entityObject().payload();
        Object reference = payload.get(name);
        if (reference == null || reference.toString().isBlank()) {
            return GuardResult.rejected("'%s' names no document".formatted(name));
        }
        return documents.isPublished(context.orgKey(), reference.toString())
                ? GuardResult.allowed()
                : GuardResult.rejected("The document in '%s' is not published".formatted(name));
    }
}
