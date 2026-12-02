package com.processpuzzle.starter.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StarterRecordProvenanceRepository extends JpaRepository<StarterRecordProvenance, UUID> {

    void deleteByOrgKey(String orgKey);

    List<StarterRecordProvenance> findByOrgKeyAndStarterId(String orgKey, String starterId);

    Optional<StarterRecordProvenance> findByOrgKeyAndStarterIdAndRecordKey(String orgKey, String starterId, String recordKey);
}
