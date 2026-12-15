package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.definition.domain.BaseEntityAttribute;
import com.processpuzzle.baseentity.definition.domain.BaseEntityDefinition;
import com.processpuzzle.baseentity.definition.domain.EntityDefinitionRepository;
import com.processpuzzle.baseentity.definition.domain.FormControlType;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectRepository;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.model.EntityObjectInput;
import com.processpuzzle.core.definition.Channel;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SeededContextRowUpgraderTest {

    private static final String ORG = "processpuzzle-testbed";

    private EntityDefinitionRepository definitionRepository;
    private EntityObjectScope objects;
    private EntityObjectRepository objectRepository;
    private SeededContextRowUpgrader upgrader;

    @BeforeEach
    void setUp() {
        definitionRepository = mock(EntityDefinitionRepository.class);
        objects = mock(EntityObjectScope.class);
        objectRepository = mock(EntityObjectRepository.class);
        upgrader = new SeededContextRowUpgrader(definitionRepository, objects, objectRepository);
    }

    @Test
    void upgradesTheExistingContextRowDefinitionAndItsReleasedCopy() {
        BaseEntityDefinition draft = definition(Channel.DRAFT, false, false);
        BaseEntityDefinition released = definition(Channel.RELEASED, false, false);
        when(definitionRepository.findByOrgKeyAndCodeAndChannel(ORG, "demo-component-one", Channel.DRAFT))
                .thenReturn(Optional.of(draft));
        when(definitionRepository.findByOrgKeyAndCodeAndChannel(ORG, "demo-component-one", Channel.RELEASED))
                .thenReturn(Optional.of(released));

        assertThat(upgrader.upgradeDefinition(ORG, seededDefinition())).isEqualTo(2);

        for (BaseEntityDefinition stored : List.of(draft, released)) {
            assertThat(stored.isCanContextObject()).isTrue();
            assertThat(stored.getAttributes()).extracting(BaseEntityAttribute::getCode).contains("name", "details");
        }
        verify(definitionRepository, times(2)).save(any(BaseEntityDefinition.class));
    }

    @Test
    void leavesAnAlreadyCustomizedDefinitionAlone() {
        BaseEntityDefinition draft = definition(Channel.DRAFT, false, true);
        when(definitionRepository.findByOrgKeyAndCodeAndChannel(ORG, "demo-component-one", Channel.DRAFT))
                .thenReturn(Optional.of(draft));

        assertThat(upgrader.upgradeDefinition(ORG, seededDefinition())).isZero();

        assertThat(draft.isCanContextObject()).isFalse();
        verify(definitionRepository, never()).save(any(BaseEntityDefinition.class));
    }

    @Test
    void ignoresDefinitionsThatAreNotTheSeededContextRow() {
        assertThat(upgrader.upgradeDefinition("other-org", seededDefinition())).isZero();
        assertThat(upgrader.upgradeDefinition(ORG, definition(Channel.DRAFT, false, false))).isZero();

        BaseEntityDefinition wrongCode = seededDefinition();
        wrongCode.setCode("other-component");
        assertThat(upgrader.upgradeDefinition(ORG, wrongCode)).isZero();
        verifyNoInteractions(definitionRepository);
    }

    @Test
    void ignoresASeedWithoutDetails() {
        BaseEntityDefinition seed = BaseEntityDefinition.builder()
                .orgKey(ORG)
                .code("demo-component-one")
                .canContextObject(true)
                .build();

        assertThat(upgrader.upgradeDefinition(ORG, seed)).isZero();
        verifyNoInteractions(definitionRepository);
    }

    @Test
    void skipsMissingAndAlreadyDetailedStoredDefinitions() {
        BaseEntityDefinition detailed = definition(Channel.RELEASED, false, true);
        when(definitionRepository.findByOrgKeyAndCodeAndChannel(ORG, "demo-component-one", Channel.DRAFT))
                .thenReturn(Optional.empty());
        when(definitionRepository.findByOrgKeyAndCodeAndChannel(ORG, "demo-component-one", Channel.RELEASED))
                .thenReturn(Optional.of(detailed));

        assertThat(upgrader.upgradeDefinition(ORG, seededDefinition())).isZero();
        verify(definitionRepository, never()).save(any(BaseEntityDefinition.class));
    }

    @Test
    void addsOnlyMissingDetailsToExistingSampleParts() {
        UUID id = UUID.randomUUID();
        Map<String, Object> payload = Map.of(
                "name", "Demo Root Alpha",
                "componentsOne", List.of(
                        Map.of("name", "Alpha one A", "note", "keep this note"),
                        Map.of("name", "Alpha one B", "details", List.of(Map.of("name", "custom detail")))));
        EntityObject root = EntityObject.builder()
                .id(id)
                .orgKey(ORG)
                .entityDefinitionCode("demo-root")
                .version(7L)
                .payload(payload)
                .build();
        when(objects.findAll(ORG, "demo-root")).thenReturn(List.of(root));
        when(objectRepository.replacePayloadKeepingVersion(eq(id), eq(ORG), eq(7L), anyMap())).thenReturn(1);

        assertThat(upgrader.upgradeInstances(ORG, List.of(seededRoot()))).isEqualTo(1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> payloadCaptor = ArgumentCaptor.forClass(Map.class);
        verify(objectRepository).replacePayloadKeepingVersion(eq(id), eq(ORG), eq(7L), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue()).containsEntry("componentsOne", List.of(
                Map.of("name", "Alpha one A", "note", "keep this note", "details", List.of(Map.of("name", "Alpha detail 1"))),
                Map.of("name", "Alpha one B", "details", List.of(Map.of("name", "custom detail")))));
    }

    @Test
    void ignoresUnknownRowsAndNonTestbedSeeds() {
        EntityObject root = EntityObject.builder()
                .id(UUID.randomUUID())
                .orgKey(ORG)
                .entityDefinitionCode("demo-root")
                .version(1L)
                .payload(Map.of("name", "Not in the seed"))
                .build();
        when(objects.findAll(ORG, "demo-root")).thenReturn(List.of(root));

        assertThat(upgrader.upgradeInstances("other-org", List.of(seededRoot()))).isZero();
        assertThat(upgrader.upgradeInstances(ORG, List.of())).isZero();
        assertThat(upgrader.upgradeInstances(ORG, List.of(seededRoot()))).isZero();
        verifyNoInteractions(objectRepository);
    }

    private static BaseEntityDefinition seededDefinition() {
        BaseEntityDefinition seed = BaseEntityDefinition.builder()
                .orgKey(ORG)
                .code("demo-component-one")
                .name("Demo Component One")
                .canContextObject(true)
                .build();
        seed.addAttribute(BaseEntityAttribute.builder().code("details").formControlType(FormControlType.EMBEDDED_COMPONENTS).build());
        return seed;
    }

    private static BaseEntityDefinition definition(Channel channel, boolean canContextObject, boolean hasDetails) {
        BaseEntityDefinition definition = BaseEntityDefinition.builder()
                .orgKey(ORG)
                .code("demo-component-one")
                .name("Demo Component One")
                .channel(channel)
                .canContextObject(canContextObject)
                .build();
        definition.addAttribute(BaseEntityAttribute.builder().code("name").build());
        if (hasDetails) {
            definition.addAttribute(BaseEntityAttribute.builder().code("details").build());
        }
        return definition;
    }

    private static EntityObjectInput seededRoot() {
        EntityObjectInput seed = new EntityObjectInput();
        seed.setEntityDefinitionCode("demo-root");
        seed.setPayload(Map.of(
                "name", "Demo Root Alpha",
                "componentsOne", List.of(Map.of(
                        "name", "Alpha one A",
                        "details", List.of(Map.of("name", "Alpha detail 1"))))));
        return seed;
    }
}