package com.processpuzzle.baseentity.instances.usecases.inbound;

import com.processpuzzle.baseentity.common.NotFoundException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.domain.RecordPlanner;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import com.processpuzzle.core.definition.CanonicalYaml;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.definition.RecordExportPort;
import java.util.TreeSet;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exports an organization's records in the {@code default-entities/} format that {@link LoadRecordsUseCase} reads (design
 * §12.7): an {@code entities} list of {@code entityDefinitionCode} and {@code payload}, in the canonical form, so the same
 * records always give the same bytes.
 *
 * <p>A reference to another record is written by that record's natural key, as the loader reads it
 * ({@code {$ref: {entity, key}}}), never by its id, so the file loads into another organization. A reference whose target
 * has no natural key, or no longer exists, cannot be written that way: the attribute is left out of the record and a warning
 * names it. Snapshot attributes, which the writer derives from the linked record, are left out too. Of a type held by a
 * common, only records owned by the requesting organization are exported.
 */
@Component
@Transactional(readOnly = true)
public class ExportRecordsUseCase implements RecordExportPort {

    /**
     * @param yaml     the file
     * @param counts   how many records of each entity type it holds, in type order
     * @param warnings what the file leaves out, and why
     */
    public record Exported(byte[] yaml, Map<String, Integer> counts, List<String> warnings) {

        /** Compares the file's content, not the array's identity: a record over an array needs this to compare by value. */
        @Override
        public boolean equals(Object other) {
            return other instanceof Exported that && Arrays.equals(yaml, that.yaml)
                    && counts.equals(that.counts) && warnings.equals(that.warnings);
        }

        @Override
        public int hashCode() {
            return Objects.hash(Arrays.hashCode(yaml), counts, warnings);
        }

        @Override
        public String toString() {
            return "Exported[yaml=" + yaml.length + " bytes, counts=" + counts + ", warnings=" + warnings + "]";
        }
    }

    private final OrganizationGuard guard;
    private final EntityObjectScope scope;
    private final EntityDefinitionLookupPort definitions;

    public ExportRecordsUseCase(OrganizationGuard guard, EntityObjectScope scope, EntityDefinitionLookupPort definitions) {
        this.guard = guard;
        this.scope = scope;
        this.definitions = definitions;
    }

    /**
     * @param codes the entity types to export; empty for every type the organization has records of
     * @throws NotFoundException for a code that is no entity type of the organization
     */
    public Exported export(String orgKey, Set<String> codes) {
        guard.requireAdministration(orgKey);
        List<EntityDefinitionView> all = definitions.findAll(orgKey, Channel.RELEASED).stream()
                .filter(definition -> !definition.embedded())
                .sorted(Comparator.comparing(EntityDefinitionView::code))
                .toList();
        for (String code : codes) {
            if (all.stream().noneMatch(definition -> definition.code().equals(code))) {
                throw new NotFoundException("No entity definition with code '%s'".formatted(code));
            }
        }
        List<String> warnings = new ArrayList<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Map<String, Object>> entities = new ArrayList<>();
        for (EntityDefinitionView definition : all.stream().filter(definition -> codes.isEmpty() || codes.contains(definition.code())).toList()) {
            boolean shared = scope.isShared(orgKey, definition.code());
            if (shared) {
                warnings.add("The type '" + definition.code() + "' is held by a common; only records owned by '" + orgKey
                        + "' are exported.");
            }
            List<Map<String, Object>> records = recordsOf(orgKey, definition, shared, warnings);
            if (!records.isEmpty()) {
                counts.put(definition.code(), records.size());
                records.forEach(payload -> entities.add(entry(definition.code(), payload)));
            }
        }
        return new Exported(CanonicalYaml.of(Map.of("entities", entities), Set.of()), counts, warnings);
    }

    private List<Map<String, Object>> recordsOf(String orgKey, EntityDefinitionView definition, boolean shared, List<String> warnings) {
        Set<String> snapshots = definitions.snapshotsOf(orgKey, definition.code()).keySet();
        List<Map<String, Object>> payloads = new ArrayList<>();
        for (EntityObject stored : scope.findAll(orgKey, definition.code())) {
            if (shared && !orgKey.equals(stored.getOwnerOrgKey())) {
                continue;
            }
            payloads.add(payloadOf(orgKey, definition, stored, snapshots, warnings));
        }
        payloads.sort(Comparator.comparing(payload -> sortKey(definition, payload)));
        return payloads;
    }

    /** One record as the file holds it: references by natural key, derived snapshot values left out. */
    private Map<String, Object> payloadOf(String orgKey, EntityDefinitionView definition, EntityObject stored, Set<String> snapshots,
                                          List<String> warnings) {
        Map<String, Object> payload = new TreeMap<>(stored.getPayload() == null ? Map.of() : stored.getPayload());
        snapshots.forEach(payload::remove);
        for (EntityAttributeView attribute : definition.attributes()) {
            if (attribute.linkedEntityType() != null && !attribute.embeddedComponent() && payload.containsKey(attribute.code())) {
                withReferenceByKey(orgKey, definition.code(), attribute, payload, warnings);
            }
        }
        return payload;
    }

    /**
     * The records of the given keys (see {@link com.processpuzzle.core.definition.RecordState}), as a records file in the
     * canonical form, sorted by key. A key whose type or record is gone from the organization is named as missing. Read only.
     */
    @Override
    public RecordExport exportRecords(String orgKey, Set<String> recordKeys) {
        List<String> warnings = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        List<Map<String, Object>> entities = new ArrayList<>();
        for (String key : new TreeSet<>(recordKeys)) {
            Optional<Map<String, Object>> entry = entryOf(orgKey, key, warnings);
            if (entry.isEmpty()) {
                missing.add(key);
            } else {
                entities.add(entry.get());
            }
        }
        return new RecordExport(CanonicalYaml.of(Map.of("entities", entities), Set.of()), missing);
    }

    /** The entry of the record with {@code key}: its type is the key's first part, its natural key the rest, as the key names it. */
    private Optional<Map<String, Object>> entryOf(String orgKey, String key, List<String> warnings) {
        int separator = key.indexOf('\u0001');
        int attributesEnd = separator < 0 ? -1 : key.indexOf('\u0001', separator + 1);
        if (attributesEnd < 0) {
            return Optional.empty();
        }
        String code = key.substring(0, separator);
        List<String> attributes = List.of(key.substring(separator + 1, attributesEnd).split(","));
        Optional<EntityDefinitionView> definition = definitions.findByCode(orgKey, code);
        if (definition.isEmpty()) {
            return Optional.empty();
        }
        Set<String> snapshots = definitions.snapshotsOf(orgKey, code).keySet();
        boolean shared = scope.isShared(orgKey, code);
        return scope.findAll(orgKey, code).stream()
                .filter(stored -> !shared || orgKey.equals(stored.getOwnerOrgKey()))
                .filter(stored -> RecordPlanner.keyOf(code, attributes, stored.getPayload()).filter(key::equals).isPresent())
                .findFirst()
                .map(stored -> entry(code, payloadOf(orgKey, definition.get(), stored, snapshots, warnings)));
    }

    /** Replaces the id (or ids) the attribute holds by references to those records' natural keys, or drops the attribute. */
    private void withReferenceByKey(String orgKey, String code, EntityAttributeView attribute, Map<String, Object> payload,
                                    List<String> warnings) {
        Object value = payload.get(attribute.code());
        List<?> ids = value instanceof List<?> list ? list : Collections.singletonList(value);
        List<Object> references = new ArrayList<>();
        for (Object id : ids) {
            Optional<Map<String, Object>> reference = referenceTo(orgKey, attribute.linkedEntityType(), id);
            if (reference.isEmpty()) {
                payload.remove(attribute.code());
                warnings.add("The '" + attribute.code() + "' of a '" + code + "' refers to a '" + attribute.linkedEntityType()
                        + "' that has no natural key or no longer exists, so the attribute is not exported.");
                return;
            }
            references.add(reference.get());
        }
        payload.put(attribute.code(), value instanceof List<?> ? references : references.getFirst());
    }

    private Optional<Map<String, Object>> referenceTo(String orgKey, String linkedType, Object id) {
        if (id == null) {
            return Optional.empty();
        }
        UUID uuid;
        try {
            uuid = UUID.fromString(id.toString());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        Optional<EntityDefinitionView> target = definitions.findByCode(orgKey, linkedType);
        Optional<EntityObject> linked = scope.find(orgKey, linkedType, uuid);
        if (target.isEmpty() || linked.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> stored = linked.get().getPayload() == null ? Map.of() : linked.get().getPayload();
        for (List<String> key : target.get().identifiers()) {
            Map<String, Object> values = new TreeMap<>();
            for (String attribute : key) {
                Object each = stored.get(attribute);
                if (each != null && !each.toString().isBlank()) {
                    values.put(attribute, each);
                }
            }
            if (values.size() == key.size()) {
                Map<String, Object> ref = new TreeMap<>();
                ref.put("entity", linkedType);
                ref.put("key", values);
                return Optional.of(Map.of(RecordPlanner.REF, ref));
            }
        }
        return Optional.empty();
    }

    private static Map<String, Object> entry(String code, Map<String, Object> payload) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("entityDefinitionCode", code);
        entry.put("payload", payload);
        return entry;
    }

    /** Orders a type's records by the values of its first natural key, then by their content. */
    private static String sortKey(EntityDefinitionView definition, Map<String, Object> payload) {
        StringBuilder key = new StringBuilder();
        if (!definition.identifiers().isEmpty()) {
            definition.identifiers().getFirst().forEach(attribute -> key.append(payload.get(attribute)).append('|'));
        }
        return key + String.valueOf(new TreeMap<>(payload));
    }
}
