package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.baseentity.common.ConflictException;
import com.processpuzzle.baseentity.instances.domain.EntityObject;
import com.processpuzzle.baseentity.instances.domain.EntityObjectScope;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionLookupPort.CreateInitializationView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EntityCreateInitializersTest {

    private static final String ORG = "acme";
    private static final UUID RACE_ID = UUID.randomUUID();
    private static final UUID BOAT_ID = UUID.randomUUID();

    private final EntityDefinitionLookupPort definitions = mock(EntityDefinitionLookupPort.class);
    private final EntityObjectScope scope = mock(EntityObjectScope.class);

    @Test
    void copiesAValueThroughAReferencePath() {
        EntityDefinitionView lap = new EntityDefinitionView("lap", false, List.of(
            reference("race", false, "race"),
            reference("participants", true, "boat")));
        EntityDefinitionView race = new EntityDefinitionView("race", false, List.of(
            reference("registrations", true, "boat")));
        EntityObject raceObject = EntityObject.builder().id(RACE_ID).entityDefinitionCode("race")
            .payload(Map.of("registrations", List.of(BOAT_ID.toString()))).build();
        when(definitions.findByCode(ORG, "lap")).thenReturn(java.util.Optional.of(lap));
        when(definitions.findByCode(ORG, "race")).thenReturn(java.util.Optional.of(race));
        when(scope.find(ORG, "race", RACE_ID)).thenReturn(java.util.Optional.of(raceObject));

        Map<String, Object> result = EntityCreateInitializers.apply(ORG, "lap",
            Map.of("race", RACE_ID.toString()), List.of(new CreateInitializationView("race.registrations", "participants")),
            definitions, scope);

        assertThat(result).containsEntry("race", RACE_ID.toString())
            .containsEntry("participants", List.of(BOAT_ID.toString()));
    }

    @Test
    void rejectsAReferenceThatCannotBeResolved() {
        EntityDefinitionView lap = new EntityDefinitionView("lap", false, List.of(reference("race", false, "race")));
        when(definitions.findByCode(ORG, "lap")).thenReturn(java.util.Optional.of(lap));

        assertThatThrownBy(() -> EntityCreateInitializers.apply(ORG, "lap", Map.of("race", "missing"),
            List.of(new CreateInitializationView("race.registrations", "participants")), definitions, scope))
            .isInstanceOf(ConflictException.class)
            .hasMessageContaining("not an object id");
    }

    private static EntityAttributeView reference(String code, boolean multi, String linkedType) {
        return new EntityAttributeView(code, ValueKindView.REFERENCE, multi, false, linkedType, false);
    }
}
