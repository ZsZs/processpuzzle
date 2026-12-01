package com.processpuzzle.baseentity.adapter.inbound;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.processpuzzle.baseentity.adapter.inbound.dto.DefaultEntitiesDocument;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner.RecordInput;
import java.io.IOException;
import java.util.List;

/** Reads a records file: the {@code default-entities/} format, an {@code entities} list of {@code entityDefinitionCode} and {@code payload}. */
public final class RecordsFile {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private RecordsFile() {
    }

    /**
     * @throws IllegalArgumentException when the bytes are not a list of entity records
     */
    public static List<RecordInput> parse(byte[] yaml) {
        try {
            DefaultEntitiesDocument document = YAML.readValue(yaml, DefaultEntitiesDocument.class);
            return document.entities().stream()
                    .map(entity -> new RecordInput(entity.getEntityDefinitionCode(), entity.getPayload()))
                    .toList();
        } catch (IOException e) {
            throw new IllegalArgumentException("The file is not a list of entity records: " + e.getMessage(), e);
        }
    }
}
