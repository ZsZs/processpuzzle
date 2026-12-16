package com.processpuzzle.app.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.List;

/**
 * Persists a {@link ModuleDefinition}'s working contexts as a JSON string column, on the same terms as
 * {@link RouteListConverter}: {@code autoApply} off and attached per field, and the mapper static because JPA
 * instantiates converters reflectively rather than as Spring beans.
 */
@Converter
public class WorkingContextListConverter implements AttributeConverter<List<WorkingContext>, String> {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private static final TypeReference<List<WorkingContext>> TYPE = new TypeReference<>() { };

    @Override
    public String convertToDatabaseColumn(List<WorkingContext> contexts) {
        if (contexts == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(contexts);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize module contexts", e);
        }
    }

    @Override
    public List<WorkingContext> convertToEntityAttribute(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, TYPE);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot deserialize module contexts", e);
        }
    }
}
