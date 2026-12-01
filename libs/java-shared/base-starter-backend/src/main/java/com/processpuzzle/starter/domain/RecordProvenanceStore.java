package com.processpuzzle.starter.domain;

import com.processpuzzle.core.definition.RecordProvenancePort;
import com.processpuzzle.core.definition.RecordState;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * {@link RecordProvenancePort} over the table of what each starter wrote. Writes join the caller's transaction, so a dry run
 * or a refused load rolls them back with the records.
 */
@Component
public class RecordProvenanceStore implements RecordProvenancePort {

    private final StarterRecordProvenanceRepository repository;
    private final Clock clock;

    public RecordProvenanceStore(StarterRecordProvenanceRepository repository, ObjectProvider<Clock> clock) {
        this.repository = repository;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    public Map<String, String> baselineOf(String orgKey, String starterId) {
        Map<String, String> baseline = new LinkedHashMap<>();
        repository.findByOrgKeyAndStarterId(orgKey, starterId).forEach(row -> baseline.put(row.getRecordKey(), row.getFingerprint()));
        return baseline;
    }

    @Override
    public void record(String orgKey, String starterId, String starterVersion, List<RecordState> owned, String importedBy) {
        Instant now = clock.instant();
        for (RecordState state : owned) {
            StarterRecordProvenance row = repository.findByOrgKeyAndStarterIdAndRecordKey(orgKey, starterId, state.recordKey())
                    .orElseGet(() -> new StarterRecordProvenance(orgKey, starterId, state.recordKey()));
            row.recordWrite(state.fingerprint(), starterVersion, now, importedBy);
            repository.save(row);
        }
    }
}
