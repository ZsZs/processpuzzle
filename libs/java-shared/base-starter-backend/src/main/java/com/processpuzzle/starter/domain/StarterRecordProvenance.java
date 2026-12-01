package com.processpuzzle.starter.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A seed record a starter wrote into an organization, and the fingerprint of it as the starter wrote it (design §12.10, 3).
 * An upgrade refreshes the record only while its stored payload still hashes to {@link #getFingerprint()}. The row is never
 * deleted: a record the starter no longer brings is kept, and the row says it was the starter's.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "starter_record_provenance",
        uniqueConstraints = @UniqueConstraint(columnNames = {"org_key", "starter_id", "record_key"}))
public class StarterRecordProvenance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "org_key", nullable = false, updatable = false)
    private String orgKey;

    @Column(name = "starter_id", nullable = false, updatable = false)
    private String starterId;

    /** The record's natural key, as the records loader names it. */
    @Column(name = "record_key", nullable = false, updatable = false, length = 1024)
    private String recordKey;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Column(nullable = false)
    private String starterVersion;

    @Column(nullable = false)
    private Instant writtenAt;

    private String writtenBy;

    public StarterRecordProvenance(String orgKey, String starterId, String recordKey) {
        this.orgKey = orgKey;
        this.starterId = starterId;
        this.recordKey = recordKey;
    }

    /** The starter wrote the record at {@code starterVersion} with this fingerprint. */
    public void recordWrite(String fingerprint, String starterVersion, Instant writtenAt, String writtenBy) {
        this.fingerprint = fingerprint;
        this.starterVersion = starterVersion;
        this.writtenAt = writtenAt;
        this.writtenBy = writtenBy;
    }
}
