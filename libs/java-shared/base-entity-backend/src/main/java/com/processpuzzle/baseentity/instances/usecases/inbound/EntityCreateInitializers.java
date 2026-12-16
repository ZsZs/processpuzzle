package com.processpuzzle.baseentity.instances.usecases.inbound;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort.CreateInitializationView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Applies the definition's generic on-create relationship initializers before a new object is validated
 * and persisted.
 */
final class EntityCreateInitializers {

    private EntityCreateInitializers() {
    }

    static Map<String, Object> apply(String orgKey, String entityCode, Map<String, Object> payload,
                                     List<CreateInitializationView> initializations,
                                     EntityDefinitionLookupPort definitions, EntityObjectScope scope) {
        if (initializations == null || initializations.isEmpty()) {
            return payload;
        }
        Map<String, Object> initialized = new LinkedHashMap<>(payload == null ? Map.of() : payload);
        for (CreateInitializationView initialization : initializations) {
            Object value = resolve(orgKey, entityCode, initialized, initialization.source(), definitions, scope);
            initialized.put(initialization.target(), copyValue(value));
        }
        return initialized;
    }

    private static Object resolve(String orgKey, String entityCode, Map<String, Object> root,
                                  String path, EntityDefinitionLookupPort definitions, EntityObjectScope scope) {
        String[] segments = path == null ? new String[0] : path.split("\\.");
        if (segments.length == 0) {
            throw new ConflictException("Cannot initialize an attribute from an empty source path.");
        }
        String currentType = entityCode;
        Map<String, Object> currentPayload = root;
        for (int index = 0; index < segments.length; index++) {
            String segment = segments[index];
            String lookupType = currentType;
            EntityDefinitionView definition = definitions.findByCode(orgKey, lookupType)
                .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle source '%s': entity type '%s' was not found."
                    .formatted(path, lookupType)));
            EntityAttributeView attribute = definition.attribute(segment);
            if (attribute == null) {
                throw new ConflictException("Cannot resolve lifecycle source '%s': attribute '%s' was not found on '%s'."
                    .formatted(path, segment, lookupType));
            }
            Object value = currentPayload.get(segment);
            if (index == segments.length - 1) {
                if (value == null) {
                    throw new ConflictException("Cannot initialize from lifecycle source '%s': it has no value.".formatted(path));
                }
                return value;
            }
            if (attribute.linkedEntityType() == null || attribute.multiValued()) {
                throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' must be a single-valued reference."
                    .formatted(path, segment));
            }
            UUID id = uuid(value, path);
            String linkedType = attribute.linkedEntityType();
            currentPayload = scope.find(orgKey, linkedType, id)
                .map(object -> object.getPayload())
                .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle source '%s': referenced '%s' of type '%s' was not found."
                    .formatted(path, id, linkedType)));
            currentType = linkedType;
        }
        throw new ConflictException("Cannot resolve lifecycle source '%s'.".formatted(path));
    }

    private static UUID uuid(Object value, String path) {
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException exception) {
            throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' is not an object id."
                .formatted(path, value));
        }
    }

    private static Object copyValue(Object value) {
        if (value instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        if (value instanceof Map<?, ?> map) {
            return new LinkedHashMap<>(map);
        }
        return value;
    }
}
