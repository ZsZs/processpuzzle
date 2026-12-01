package com.processpuzzle.core.definition;

import java.util.List;
import java.util.Map;

/**
 * Loads the records of one bundle file — the seed data of a starter or common — into one organization.
 *
 * <p>Implemented by the feature that owns the records, and collected by {@code base-starter-backend}, which calls it for
 * every {@code records} file after the definitions are written, so the records' definitions and rules exist. A record the
 * organization already has, that the starter never wrote, is left as it is; a record the starter wrote is refreshed only
 * while the organization has left it unchanged, and never deleted (design §12.10, 3). {@link #loadFor} is that rule; {@link #load}
 * is the first load of a starter, with nothing recorded yet.
 *
 * <p>An implementation must write through the transaction it is called in and must not commit it: a refused file makes
 * the importer roll the whole bundle back.
 */
public interface RecordImportParticipant {

    /**
     * Loads the records of one file, all or nothing: when any record is refused, the result carries the reasons and the
     * importer rolls back. Items are the records created; records that were already present are not reported.
     *
     * @param fileName the file's path inside the bundle, for error messages
     */
    ParticipantResult load(String orgKey, String fileName, byte[] yaml);

    /**
     * As {@link #load}, for a starter that owns the records recorded in {@code baseline} (record key to fingerprint): such a
     * record is refreshed when its fingerprint still matches, and kept when the organization changed it. Returns what the
     * starter owns afterwards, to be recorded with {@link RecordProvenancePort}.
     *
     * <p>The default loads without tracking, for a feature that cannot tell its records apart; it owns nothing.
     * A feature that can track implements this and answers {@link #load} with an empty baseline.
     */
    default RecordLoad loadFor(String orgKey, String fileName, byte[] yaml, Map<String, String> baseline) {
        return new RecordLoad(load(orgKey, fileName, yaml), List.of());
    }
}
