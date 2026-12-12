package com.processpuzzle.app.domain;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/** Stores a layout's positions as one JSON text column: they are always read and written whole. */
@Converter
public class ModelMapPositionsConverter implements AttributeConverter<List<ModelMapPosition>, String> {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<ModelMapPosition>> LIST_TYPE = new TypeReference<>() {
    };

    @Override
    public String convertToDatabaseColumn(List<ModelMapPosition> attribute) {
        try {
            return MAPPER.writeValueAsString(attribute == null ? List.of() : attribute);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to serialize model map positions to JSON", e);
        }
    }

    @Override
    public List<ModelMapPosition> convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(dbData, LIST_TYPE);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to deserialize model map positions from JSON", e);
        }
    }
}
