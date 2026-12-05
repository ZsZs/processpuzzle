package com.processpuzzle.app.usecase.port;

import java.util.Locale;
import java.util.Set;

/**
 * The media types an app asset may be stored as — the mime-type reference list the platform keeps. The host supplies it:
 * base-app does not know where the list lives. An empty list refuses nothing, so a deployment without the list is not
 * blocked from uploading.
 */
public interface MimeTypeCatalog {

    /** For a host without a reference list: accepts every type. */
    MimeTypeCatalog NONE = Set::of;

    /** The accepted types, as {@code type/subtype}; empty when there is no list. */
    Set<String> acceptedMimeTypes();

    default boolean accepts(String mimeType) {
        Set<String> accepted = acceptedMimeTypes();
        return accepted.isEmpty() || accepted.contains(mimeType.toLowerCase(Locale.ROOT));
    }
}
