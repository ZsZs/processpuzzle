package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectRepository;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.model.EntityObjectInput;
import com.processpuzzle.core.definition.Channel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Brings the testbed's context-row demonstration up to its seed without replacing existing sample data. */
@Component
@Transactional
public class SeededContextRowUpgrader {

    private static final String DEMO_ROOT = "demo-root";
    private static final String DEMO_COMPONENT_ONE = "demo-component-one";
    private static final String TESTBED_ORG = "processpuzzle-testbed";
    private static final String DETAILS = "details";
    private static final String COMPONENTS_ONE = "componentsOne";

    private final EntityDefinitionRepository definitionRepository;
    private final EntityObjectScope objects;
    private final EntityObjectRepository objectRepository;

    public SeededContextRowUpgrader(EntityDefinitionRepository definitionRepository, EntityObjectScope objects,
                                    EntityObjectRepository objectRepository) {
        this.definitionRepository = definitionRepository;
        this.objects = objects;
        this.objectRepository = objectRepository;
    }

    /** Adds the new context-row capability and embedded details attribute to the existing demo definition. */
    public int upgradeDefinition(String orgKey, BaseEntityDefinition seed) {
        if (!TESTBED_ORG.equals(orgKey) || !DEMO_COMPONENT_ONE.equals(seed.getCode()) || !seed.isCanContextObject()) {
            return 0;
        }
        Optional<BaseEntityAttribute> details = seed.getAttributes().stream()
                .filter(attribute -> DETAILS.equals(attribute.getCode())).findFirst();
        if (details.isEmpty()) {
            return 0;
        }

        int upgraded = 0;
        for (Channel channel : List.of(Channel.DRAFT, Channel.RELEASED)) {
            Optional<BaseEntityDefinition> stored = definitionRepository
                    .findByOrgKeyAndCodeAndChannel(orgKey, DEMO_COMPONENT_ONE, channel);
            if (stored.isEmpty() || stored.get().getAttributes().stream()
                    .anyMatch(attribute -> DETAILS.equals(attribute.getCode()))) {
                continue;
            }

            stored.get().setCanContextObject(true);
            stored.get().addAttribute(details.get().copy());
            definitionRepository.save(stored.get());
            upgraded++;
        }
        return upgraded;
    }

    /** Fills only missing details on the existing seeded Demo Root rows. */
    public int upgradeInstances(String orgKey, List<EntityObjectInput> seedInstances) {
        if (!TESTBED_ORG.equals(orgKey)) {
            return 0;
        }
        Map<String, Map<String, Object>> seededRoots = seededRoots(seedInstances);
        if (seededRoots.isEmpty()) {
            return 0;
        }

        int upgraded = 0;
        for (EntityObject root : objects.findAll(orgKey, DEMO_ROOT)) {
            if (upgradeRoot(root, seededRoots)) {
                upgraded++;
            }
        }
        return upgraded;
    }

    private static Map<String, Map<String, Object>> seededRoots(List<EntityObjectInput> seedInstances) {
        Map<String, Map<String, Object>> seededRoots = new LinkedHashMap<>();
        for (EntityObjectInput seed : seedInstances) {
            if (DEMO_ROOT.equals(seed.getEntityDefinitionCode()) && seed.getPayload() != null) {
                Object name = seed.getPayload().get("name");
                if (name != null) {
                    seededRoots.put(name.toString(), seed.getPayload());
                }
            }
        }
        return seededRoots;
    }

    private boolean upgradeRoot(EntityObject root, Map<String, Map<String, Object>> seededRoots) {
        Object name = root.getPayload().get("name");
        Map<String, Object> seed = name == null ? null : seededRoots.get(name.toString());
        if (seed == null) {
            return false;
        }
        Map<String, Object> payload = withMissingDetails(root.getPayload(), seed);
        return !payload.equals(root.getPayload())
                && objectRepository.replacePayloadKeepingVersion(root.getId(), root.getOrgKey(), root.getVersion(), payload) == 1;
    }

    private static Map<String, Object> withMissingDetails(Map<String, Object> payload, Map<String, Object> seed) {
        if (!(payload.get(COMPONENTS_ONE) instanceof List<?> parts)
                || !(seed.get(COMPONENTS_ONE) instanceof List<?> seededParts)) {
            return payload;
        }

        Map<String, Map<String, Object>> seedByName = partsByName(seededParts);
        List<Object> upgradedParts = new ArrayList<>();
        boolean changed = false;
        for (Object part : parts) {
            if (!(part instanceof Map<?, ?> values)) {
                upgradedParts.add(part);
                continue;
            }
            Map<String, Object> partValues = stringKeyedCopy(values);
            Object partName = partValues.get("name");
            Map<String, Object> seededPart = partName == null ? null : seedByName.get(partName.toString());
            Object seededDetails = seededPart == null ? null : seededPart.get(DETAILS);
            if (seededDetails != null && !partValues.containsKey(DETAILS)) {
                partValues.put(DETAILS, copyValue(seededDetails));
                upgradedParts.add(partValues);
                changed = true;
            } else {
                upgradedParts.add(part);
            }
        }
        if (!changed) {
            return payload;
        }

        Map<String, Object> upgraded = new LinkedHashMap<>(payload);
        upgraded.put(COMPONENTS_ONE, upgradedParts);
        return upgraded;
    }

    private static Map<String, Map<String, Object>> partsByName(List<?> parts) {
        Map<String, Map<String, Object>> byName = new LinkedHashMap<>();
        for (Object part : parts) {
            if (part instanceof Map<?, ?> values) {
                Map<String, Object> partValues = stringKeyedCopy(values);
                Object name = partValues.get("name");
                if (name != null) {
                    byName.put(name.toString(), partValues);
                }
            }
        }
        return byName;
    }

    private static Map<String, Object> stringKeyedCopy(Map<?, ?> values) {
        Map<String, Object> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (key instanceof String stringKey) {
                copy.put(stringKey, value);
            }
        });
        return copy;
    }

    private static Object copyValue(Object value) {
        if (value instanceof List<?> values) {
            return values.stream().map(item -> item instanceof Map<?, ?> map ? stringKeyedCopy(map) : item).toList();
        }
        return value;
    }
}