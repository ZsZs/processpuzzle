package com.processpuzzle.baseentity.instances.usecases.inbound;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort.CreateInitializationView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Applies the definitions' on-create initializers. A source path is always resolved from the top-level record being
 * saved, so an embedded item can copy what its record holds. The root's own initializers run only when the root is
 * created; an embedded item gets its initializers when it is new to the stored payload, whether the root is created or
 * updated.
 */
final class EntityCreateInitializers {

    private EntityCreateInitializers() {
    }

    /** Prefix of a source that names the records of an entity referencing the root, rather than a path from it. */
    static final String INVERSE = "inverse:";
    /** The record's own id, as a value of a {@link CreateInitializationView#map()}. */
    static final String ID = "$id";
    private static final String MAP_PATH = "[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*){0,4}";

    /**
     * @param rootId the id of the root record; null when it is being created, as nothing can reference it yet
     * @param stored the stored payload of the root when it is being updated; null when it is being created
     */
    static Map<String, Object> apply(String orgKey, String rootCode, UUID rootId, Map<String, Object> payload, Map<String, Object> stored,
                                     EntityDefinitionLookupPort definitions, EntityObjectScope scope) {
        Map<String, List<Object>> referencing = new HashMap<>();
        Map<String, Object> root = payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload);
        if (stored == null) {
            root = initialize(new Source(orgKey, rootCode, rootId, root, definitions, scope, referencing), rootCode, root,
                definitions.onCreateInitializations(orgKey, rootCode));
        }
        return walk(new Source(orgKey, rootCode, rootId, root, definitions, scope, referencing), rootCode, root,
            stored == null ? Map.of() : stored);
    }

    /**
     * What every initializer of one save reads: the organization, the root record and the lookups. {@code referencing}
     * memoizes the inverse sources of the save, which every new item of a collection would otherwise scan again.
     */
    private record Source(String orgKey, String rootCode, UUID rootId, Map<String, Object> rootPayload,
                          EntityDefinitionLookupPort definitions, EntityObjectScope scope, Map<String, List<Object>> referencing) {
    }

    /** Descends into the multi-valued embedded collections, initializing every item that is new to the stored payload. */
    private static Map<String, Object> walk(Source source, String type, Map<String, Object> payload, Map<String, Object> stored) {
        EntityDefinitionView definition = source.definitions().findByCode(source.orgKey(), type).orElse(null);
        if (definition == null) {
            return payload;
        }
        Map<String, Object> result = new LinkedHashMap<>(payload);
        for (EntityAttributeView attribute : definition.attributes()) {
            Object value = payload.get(attribute.code());
            if (attribute.embeddedComponent() && attribute.multiValued() && value instanceof List<?> items) {
                result.put(attribute.code(), walkItems(source, attribute, items, stored));
            }
        }
        return result;
    }

    private static List<Object> walkItems(Source source, EntityAttributeView attribute, List<?> items, Map<String, Object> stored) {
        List<?> storedItems = stored.get(attribute.code()) instanceof List<?> list ? list : List.of();
        List<Object> walked = new ArrayList<>(items.size());
        for (Object item : items) {
            walked.add(walkItem(source, attribute.linkedEntityType(), item, storedItems));
        }
        return walked;
    }

    private static Object walkItem(Source source, String componentType, Object item, List<?> storedItems) {
        if (!(item instanceof Map<?, ?> map)) {
            return item;
        }
        Map<String, Object> itemPayload = copy(map);
        Map<String, Object> storedItem = findStored(storedItems, itemPayload.get(EmbeddedItemIdentity.ITEM_ID));
        if (storedItem == null) {
            itemPayload = initialize(source, componentType, itemPayload,
                source.definitions().onCreateInitializations(source.orgKey(), componentType));
        }
        return walk(source, componentType, itemPayload, storedItem == null ? Map.of() : storedItem);
    }

    private static Map<String, Object> initialize(Source source, String targetType, Map<String, Object> target,
                                                  List<CreateInitializationView> initializations) {
        Map<String, Object> initialized = new LinkedHashMap<>(target);
        for (CreateInitializationView initialization : initializations) {
            Resolved resolved = resolve(source, initialization.source());
            initialized.put(initialization.target(),
                valueFor(source, targetType, initialization.target(), initialization.source(), initialization.map(), resolved));
        }
        return initialized;
    }

    private static Map<String, Object> findStored(List<?> storedItems, Object id) {
        if (id == null) {
            return null;
        }
        for (Object stored : storedItems) {
            if (stored instanceof Map<?, ?> map && Objects.equals(id, map.get(EmbeddedItemIdentity.ITEM_ID))) {
                return copy(map);
            }
        }
        return null;
    }

    /** A resolved source: its value, and the type and cardinality of the attribute that holds it. */
    private record Resolved(Object value, String linkedType, boolean multiValued) {
    }

    /** Walks the source path from the root record through single-valued references; the last segment is the value. */
    private static Resolved resolve(Source source, String path) {
        if (path != null && path.startsWith(INVERSE)) {
            return inverse(source, path);
        }
        String[] segments = path == null ? new String[0] : path.split("\\.");
        if (segments.length == 0) {
            throw new ConflictException("Cannot initialize an attribute from an empty source path.");
        }
        String currentType = source.rootCode();
        Map<String, Object> currentPayload = source.rootPayload();
        for (int index = 0; index < segments.length; index++) {
            String segment = segments[index];
            String lookupType = currentType;
            EntityDefinitionView definition = source.definitions().findByCode(source.orgKey(), lookupType)
                .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle source '%s': entity type '%s' was not found."
                    .formatted(path, lookupType)));
            EntityAttributeView attribute = definition.attribute(segment);
            if (attribute == null) {
                throw new ConflictException("Cannot resolve lifecycle source '%s': attribute '%s' was not found on '%s'."
                    .formatted(path, segment, lookupType));
            }
            Object value = currentPayload.get(segment);
            if (index == segments.length - 1) {
                return resolveLastSegment(path, attribute, value);
            }
            if (attribute.linkedEntityType() == null || attribute.multiValued()) {
                throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' must be a single-valued reference."
                    .formatted(path, segment));
            }
            UUID id = uuid(value, path);
            String linkedType = attribute.linkedEntityType();
            currentPayload = source.scope().find(source.orgKey(), linkedType, id)
                .map(EntityObject::getPayload)
                .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle source '%s': referenced '%s' of type '%s' was not found."
                    .formatted(path, id, linkedType)));
            currentType = linkedType;
        }
        throw new ConflictException("Cannot resolve lifecycle source '%s'.".formatted(path));
    }

    private static Resolved resolveLastSegment(String path, EntityAttributeView attribute, Object value) {
        if (value == null && attribute.multiValued()) {
            return new Resolved(List.of(), attribute.linkedEntityType(), true);
        }
        if (value == null) {
            throw new ConflictException("Cannot initialize from lifecycle source '%s': it has no value.".formatted(path));
        }
        return new Resolved(value, attribute.linkedEntityType(), attribute.multiValued());
    }

    /**
     * The records of {@code entity} whose {@code reference} names the root record, as the caller sees them. A root being
     * created has none. Only a single-valued reference to the root's own type is accepted.
     */
    private static Resolved inverse(Source source, String path) {
        String spec = path.substring(INVERSE.length());
        int dot = spec.lastIndexOf('.');
        if (dot <= 0 || dot == spec.length() - 1) {
            throw new ConflictException("Cannot resolve lifecycle source '%s': expected inverse:<entity>.<reference>.".formatted(path));
        }
        String entity = spec.substring(0, dot);
        String reference = spec.substring(dot + 1);
        EntityDefinitionView definition = source.definitions().findByCode(source.orgKey(), entity).orElseThrow(
            () -> new ConflictException("Cannot resolve lifecycle source '%s': entity type '%s' was not found.".formatted(path, entity)));
        if (definition.embedded()) {
            throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' is embedded and has no records of its own."
                .formatted(path, entity));
        }
        EntityAttributeView attribute = definition.attribute(reference);
        if (attribute == null || attribute.multiValued() || !source.rootCode().equals(attribute.linkedEntityType())) {
            throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' must be a single-valued reference to '%s'."
                .formatted(path, reference, source.rootCode()));
        }
        if (source.rootId() == null) {
            return new Resolved(List.of(), entity, true);
        }
        List<Object> referencing = source.referencing().computeIfAbsent(entity + '.' + reference, key -> {
            String rootId = source.rootId().toString();
            return source.scope().findAll(source.orgKey(), entity).stream()
                .filter(object -> rootId.equals(String.valueOf(object.getPayload().get(reference))))
                .map(object -> (Object) object.getId().toString())
                .toList();
        });
        return new Resolved(referencing, entity, true);
    }

    /**
     * The value a target receives. A multi-valued embedded target filled from a multi-valued reference gets one item per
     * referenced record, each holding that record's reference: a list of registrations becomes a list of participants.
     * A multi-valued source cannot fill a single-valued target.
     */
    private static Object valueFor(Source source, String targetType, String targetCode, String path, Map<String, String> map,
                                   Resolved resolved) {
        EntityAttributeView target = source.definitions().findByCode(source.orgKey(), targetType)
            .map(definition -> definition.attribute(targetCode)).orElse(null);
        if (target != null && target.embeddedComponent() && target.multiValued() && resolved.linkedType() != null
            && resolved.value() instanceof List<?> ids) {
            return map.isEmpty()
                ? itemsReferencing(source, target, resolved.linkedType(), ids)
                : mappedItems(source, target, resolved.linkedType(), ids, map);
        }
        if (target != null && !target.multiValued() && path != null && path.startsWith(INVERSE)) {
            throw new ConflictException("'%s' is single-valued and cannot take the many records of '%s'.".formatted(targetCode, path));
        }
        return copyValue(resolved.value());
    }

    private static EntityDefinitionView itemDefinition(Source source, EntityAttributeView target) {
        return source.definitions().findByCode(source.orgKey(), target.linkedEntityType())
            .orElseThrow(() -> new ConflictException("Cannot initialize '%s': its item type '%s' was not found."
                .formatted(target.code(), target.linkedEntityType())));
    }

    private static List<Map<String, Object>> itemsReferencing(Source source, EntityAttributeView target, String referencedType, List<?> ids) {
        EntityDefinitionView item = itemDefinition(source, target);
        List<EntityAttributeView> references = item.attributes().stream()
            .filter(attribute -> !attribute.embeddedComponent() && !attribute.multiValued()
                && ValueKindView.REFERENCE == attribute.valueKind() && referencedType.equals(attribute.linkedEntityType()))
            .toList();
        if (references.size() != 1) {
            throw new ConflictException("'%s' must hold exactly one reference to '%s' to be initialized from it."
                .formatted(target.linkedEntityType(), referencedType));
        }
        String key = references.get(0).code();
        List<Map<String, Object>> items = new ArrayList<>(ids.size());
        for (Object id : ids) {
            Map<String, Object> reference = new LinkedHashMap<>();
            reference.put(key, id.toString());
            items.add(withSnapshots(source, item, reference));
        }
        return items;
    }

    /**
     * One item per record, each attribute taken from the record as the map names it. The map is checked against both
     * definitions before any record is read: every key must be an attribute of the item, every value {@code $id} or an
     * attribute of the record, and the two must hold the same kind of value.
     */
    private static List<Map<String, Object>> mappedItems(Source source, EntityAttributeView target, String recordType, List<?> ids,
                                                         Map<String, String> map) {
        EntityDefinitionView item = itemDefinition(source, target);
        checkMap(source, target, item, recordType, map);
        List<Map<String, Object>> items = new ArrayList<>(ids.size());
        for (Object id : ids) {
            UUID recordId = uuid(id, target.code());
            EntityObject object = source.scope().find(source.orgKey(), recordType, recordId)
                .orElseThrow(() -> new ConflictException("Cannot initialize '%s': record '%s' of type '%s' was not found."
                    .formatted(target.code(), recordId, recordType)));
            Map<String, Object> itemPayload = new LinkedHashMap<>();
            map.forEach((itemAttribute, recordAttribute) -> {
                Object value = ID.equals(recordAttribute) ? recordId.toString()
                    : resolveMappedValue(source, recordType, object.getPayload(), recordAttribute);
                if (value != null) {
                    itemPayload.put(itemAttribute, copyValue(value));
                }
            });
            items.add(withSnapshots(source, item, itemPayload));
        }
        return items;
    }

    /** Every key an item attribute, every value {@code $id} or a same-kind path on the record. */
    private static void checkMap(Source source, EntityAttributeView target, EntityDefinitionView item, String recordType,
                                 Map<String, String> map) {
        source.definitions().findByCode(source.orgKey(), recordType)
            .orElseThrow(() -> new ConflictException("Cannot initialize '%s': its record type '%s' was not found."
                .formatted(target.code(), recordType)));
        map.forEach((itemAttribute, recordAttribute) -> {
            EntityAttributeView to = item.attribute(itemAttribute);
            if (to == null) {
                throw new ConflictException("'%s' maps to '%s', which '%s' does not have.".formatted(target.code(), itemAttribute, item.code()));
            }
            if (ID.equals(recordAttribute)) {
                if (ValueKindView.REFERENCE != to.valueKind() || !recordType.equals(to.linkedEntityType())) {
                    throw new ConflictException("'%s' takes the id of '%s', so it must be a reference to '%s'."
                        .formatted(itemAttribute, recordType, recordType));
                }
                return;
            }
            EntityAttributeView from = mappedAttribute(source, itemAttribute, recordType, recordAttribute);
            if (!sameKind(from, to)) {
                throw new ConflictException("'%s' of '%s' and '%s' of '%s' do not hold the same kind of value."
                    .formatted(recordAttribute, recordType, itemAttribute, item.code()));
            }
        });
    }

    private static EntityAttributeView mappedAttribute(Source source, String itemAttribute, String recordType, String path) {
        if (path == null || !path.matches(MAP_PATH)) {
            throw new ConflictException("'%s' maps from '%s', which is not a valid attribute path.".formatted(itemAttribute, path));
        }
        String[] segments = path.split("\\.");
        String currentType = recordType;
        for (int index = 0; index < segments.length; index++) {
            String type = currentType;
            EntityDefinitionView definition = source.definitions().findByCode(source.orgKey(), type)
                .orElseThrow(() -> new ConflictException("Cannot initialize '%s': record type '%s' was not found."
                    .formatted(itemAttribute, type)));
            EntityAttributeView attribute = definition.attribute(segments[index]);
            if (attribute == null) {
                throw new ConflictException("'%s' maps from '%s', which '%s' does not have."
                    .formatted(itemAttribute, path, recordType));
            }
            if (index == segments.length - 1) {
                return attribute;
            }
            if (ValueKindView.REFERENCE != attribute.valueKind() || attribute.linkedEntityType() == null || attribute.multiValued()) {
                throw new ConflictException("'%s' maps through '%s', which must be a single-valued reference."
                    .formatted(itemAttribute, segments[index]));
            }
            currentType = attribute.linkedEntityType();
        }
        throw new ConflictException("'%s' maps from '%s', which is not a valid attribute path.".formatted(itemAttribute, path));
    }

    private static Object resolveMappedValue(Source source, String recordType, Map<String, Object> recordPayload, String path) {
        String[] segments = path.split("\\.");
        String currentType = recordType;
        Map<String, Object> currentPayload = recordPayload;
        for (int index = 0; index < segments.length; index++) {
            String segment = segments[index];
            Object value = currentPayload.get(segment);
            if (index == segments.length - 1 || value == null) {
                return value;
            }
            String type = currentType;
            EntityDefinitionView definition = source.definitions().findByCode(source.orgKey(), currentType)
                .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle map '%s': entity type '%s' was not found."
                    .formatted(path, type)));
            EntityAttributeView attribute = definition.attribute(segment);
            if (attribute == null || ValueKindView.REFERENCE != attribute.valueKind() || attribute.linkedEntityType() == null || attribute.multiValued()) {
                throw new ConflictException("Cannot resolve lifecycle map '%s': '%s' must be a single-valued reference."
                    .formatted(path, segment));
            }
            String nextSegment = segments[index + 1];
            Object snapshot = currentPayload.get(segment + EntitySnapshots.SUFFIX);
            if (snapshot instanceof Map<?, ?> snapshotPayload && snapshotPayload.containsKey(nextSegment)) {
                currentPayload = copy(snapshotPayload);
            } else {
                UUID id = uuid(value, path);
                currentPayload = source.scope().find(source.orgKey(), attribute.linkedEntityType(), id)
                    .map(EntityObject::getPayload)
                    .orElseThrow(() -> new ConflictException("Cannot resolve lifecycle map '%s': referenced '%s' of type '%s' was not found."
                        .formatted(path, id, attribute.linkedEntityType())));
            }
            currentType = attribute.linkedEntityType();
        }
        return null;
    }

    private static boolean sameKind(EntityAttributeView from, EntityAttributeView to) {
        if (ValueKindView.REFERENCE == to.valueKind()) {
            return ValueKindView.REFERENCE == from.valueKind() && Objects.equals(to.linkedEntityType(), from.linkedEntityType());
        }
        return from.valueKind() == to.valueKind();
    }

    private static Map<String, Object> withSnapshots(Source source, EntityDefinitionView item, Map<String, Object> payload) {
        return EntitySnapshots.withSnapshots(payload, source.definitions().snapshotsOf(source.orgKey(), item.code()), null,
            (linkedType, linkedId) -> source.scope().findSnapshotPayload(source.orgKey(), linkedType, linkedId));
    }

    private static UUID uuid(Object value, String path) {
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException exception) {
            throw new ConflictException("Cannot resolve lifecycle source '%s': '%s' is not an object id."
                .formatted(path, value));
        }
    }

    private static Map<String, Object> copy(Map<?, ?> map) {
        Map<String, Object> copy = new LinkedHashMap<>();
        map.forEach((key, value) -> copy.put(String.valueOf(key), value));
        return copy;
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
