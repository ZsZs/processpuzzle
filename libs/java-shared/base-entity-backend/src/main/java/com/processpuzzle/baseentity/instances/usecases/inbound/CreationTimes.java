package com.processpuzzle.baseentity.instances.usecases.inbound;

import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * The creation-time attributes of a definition (a CREATION_TIME control) are written by the server, never by the client:
 * on create they take the server time, and on update they keep the stored value, so the form cannot change them.
 *
 * <p>An update that leaves one out, or sends a different value, gets the stored value back; a record stored before the
 * attribute existed gets none, and the attribute is then absent from it.
 */
final class CreationTimes {

    private CreationTimes() {
    }

    /** The submitted payload with every creation-time attribute set to {@code now}. */
    static Map<String, Object> stamp(EntityDefinitionView definition, Map<String, Object> payload, Instant now) {
        Map<String, Object> effective = new HashMap<>(payload);
        for (EntityAttributeView attribute : definition.attributes()) {
            if (attribute.creationTime()) {
                effective.put(attribute.code(), now.toString());
            }
        }
        return effective;
    }

    /** The submitted payload with every creation-time attribute put back to its stored value, or removed when none was stored. */
    static Map<String, Object> keepStored(EntityDefinitionView definition, Map<String, Object> stored, Map<String, Object> payload) {
        Map<String, Object> storedPayload = stored == null ? Map.of() : stored;
        Map<String, Object> effective = new HashMap<>(payload);
        for (EntityAttributeView attribute : definition.attributes()) {
            if (!attribute.creationTime()) {
                continue;
            }
            if (storedPayload.containsKey(attribute.code())) {
                effective.put(attribute.code(), storedPayload.get(attribute.code()));
            } else {
                effective.remove(attribute.code());
            }
        }
        return effective;
    }
}
