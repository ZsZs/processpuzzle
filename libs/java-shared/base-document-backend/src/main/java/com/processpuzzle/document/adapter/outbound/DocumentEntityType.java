package com.processpuzzle.document.adapter.outbound;

import com.processpuzzle.core.definition.HostEntityTypes;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Declares {@code Document} as an entity type the host serves, so a definition can refer to a document
 * ({@code linkedEntityType: Document}) and a release resolves the reference although no organization defines it.
 */
@Component
public class DocumentEntityType implements HostEntityTypes {

    public static final String NAME = "Document";

    @Override
    public Set<String> names() {
        return Set.of(NAME);
    }
}
