package com.processpuzzle.core.definition;

import java.util.List;
import java.util.Map;

/**
 * Which seed records a starter owns in an organization, with the fingerprint each had when the starter last wrote it.
 * Implemented by base-starter, which stores it; the records loader asks it for the baseline of an upgrade and tells it what
 * was written. Joins the caller's transaction, so a dry run or a refused load leaves nothing behind.
 */
public interface RecordProvenancePort {

    /** The starter's records in the organization, by record key, with their recorded fingerprints. Empty when none. */
    Map<String, String> baselineOf(String orgKey, String starterId);

    /**
     * Records what the starter now owns: each state is written, or replaces the one the starter recorded before. A record the
     * starter had and no longer lists keeps its row: an upgrade never forgets a record, so a later upgrade still knows it was
     * the starter's.
     */
    void record(String orgKey, String starterId, String starterVersion, List<RecordState> owned, String importedBy);
}
