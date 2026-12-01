package com.processpuzzle.core.definition;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The records an organization holds, by the keys a starter knows them by ({@link RecordState#recordKey()}), written as a records
 * file. Implemented by the feature that stores the records, so that base-starter does not read the entity format. Read only.
 */
public interface RecordExportPort {

    /**
     * @param recordKeys the records to export, by key
     * @return the records file (the {@code default-entities} format, canonical, sorted by key), and the keys the organization no
     *         longer holds a record of
     */
    RecordExport exportRecords(String orgKey, Set<String> recordKeys);

    /** @param missing the keys with no record in the organization any more */
    record RecordExport(byte[] yaml, List<String> missing) {

        /** Compares the file's content, not the array's identity: a record over an array needs this to compare by value. */
        @Override
        public boolean equals(Object other) {
            return other instanceof RecordExport that && Arrays.equals(yaml, that.yaml) && missing.equals(that.missing);
        }

        @Override
        public int hashCode() {
            return Objects.hash(Arrays.hashCode(yaml), missing);
        }

        @Override
        public String toString() {
            return "RecordExport[yaml=" + yaml.length + " bytes, missing=" + missing + "]";
        }
    }
}
