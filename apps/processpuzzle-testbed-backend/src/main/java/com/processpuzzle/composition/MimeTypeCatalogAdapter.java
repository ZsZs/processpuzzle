package com.processpuzzle.composition;

import com.processpuzzle.app.usecase.port.MimeTypeCatalog;
import com.processpuzzle.baseentity.api.EntityObjectAccess;
import com.processpuzzle.core.tenancy.PlatformCommon;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Supplies base-app with the accepted media types: the {@code mime-type} records of the platform common, read where they are
 * stored. Read on each upload, so a maintainer's change applies at once; the list is small.
 */
@Component
public class MimeTypeCatalogAdapter implements MimeTypeCatalog {

    private static final String MIME_TYPE_ATTRIBUTE = "mimeType";

    private final EntityObjectAccess entities;

    public MimeTypeCatalogAdapter(EntityObjectAccess entities) {
        this.entities = entities;
    }

    @Override
    public Set<String> acceptedMimeTypes() {
        return entities.findAll(PlatformCommon.KEY, "mime-type").stream()
            .map(record -> record.payload().get(MIME_TYPE_ATTRIBUTE))
            .filter(String.class::isInstance)
            .map(value -> ((String) value).toLowerCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());
    }
}
