package com.processpuzzle.core.definition;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The one canonical YAML form an export writes its files in: the same definition always gives the same bytes, so that an
 * export can be committed and a later one shows only what changed. Object keys are sorted at every depth, nulls and a
 * caller-named set of volatile fields (ids, versions, audit timestamps, release state) are left out wherever they occur,
 * LF line endings, one trailing newline, no document marker, long lines not folded.
 *
 * <p>The order of a list is kept: a caller whose list is a set sorts it before it comes here, because only the caller
 * knows whether its order means anything. Dates are written as the caller's value serializes without a {@code java.time}
 * module, so a caller clears audit timestamps (as {@link CanonicalJson}'s callers do).
 */
public final class CanonicalYaml {

    private static final ObjectMapper TREE = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .disable(YAMLGenerator.Feature.SPLIT_LINES)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
            .enable(YAMLGenerator.Feature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
            .enable(YAMLGenerator.Feature.LITERAL_BLOCK_STYLE)
            .enable(YAMLGenerator.Feature.INDENT_ARRAYS_WITH_INDICATOR));

    private CanonicalYaml() {
    }

    /**
     * @param value          any Jackson-serializable value, written as one YAML document
     * @param volatileFields field names dropped wherever they occur
     */
    public static byte[] of(Object value, Set<String> volatileFields) {
        JsonNode canonical = canonical(TREE.valueToTree(value), volatileFields);
        try {
            return YAML.writeValueAsBytes(canonical);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to write canonical YAML", e);
        }
    }

    private static JsonNode canonical(JsonNode node, Set<String> volatileFields) {
        if (node instanceof ObjectNode object) {
            ObjectNode sorted = JsonNodeFactory.instance.objectNode();
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            for (String name : names) {
                JsonNode child = object.get(name);
                if (!volatileFields.contains(name) && !child.isNull()) {
                    sorted.set(name, canonical(child, volatileFields));
                }
            }
            return sorted;
        }
        if (node instanceof ArrayNode array) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            array.forEach(child -> copy.add(canonical(child, volatileFields)));
            return copy;
        }
        return node;
    }
}
