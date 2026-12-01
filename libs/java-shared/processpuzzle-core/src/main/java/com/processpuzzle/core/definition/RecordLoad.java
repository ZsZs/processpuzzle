package com.processpuzzle.core.definition;

import java.util.List;

/**
 * The outcome of loading one records file for a starter.
 *
 * @param result the records created and updated, or why the file was refused
 * @param owned  the records the starter owns after the load: the ones it created or refreshed. A record the organization
 *               changed, or one that was already there and never came from the starter, is not listed; its recorded
 *               fingerprint is left as it was.
 */
public record RecordLoad(ParticipantResult result, List<RecordState> owned) {

    public RecordLoad {
        owned = owned == null ? List.of() : List.copyOf(owned);
    }
}
