package com.processpuzzle.core.definition;

/**
 * A seed record a starter owns after loading a records file: the record's key, and the fingerprint of its stored payload
 * taken just after the write. An upgrade refreshes the record only while the organization has left it as this fingerprint
 * says (design §12.10, 3). The key is opaque to the starter: it names the record the way the feature that stores it reads
 * it back, which is the only thing that compares keys.
 *
 * @param recordKey   the record's natural key, as the feature names it
 * @param fingerprint a hash of the stored payload, as the feature computes it
 */
public record RecordState(String recordKey, String fingerprint) {
}
