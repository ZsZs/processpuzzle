package com.processpuzzle.baseentity.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EntityLifecycleTest {

    /** A reloaded definition must compare equal to the one stored, or every load looks like a change. */
    @Test
    void aLifecycleWithTheSameInitializationsIsEqual() {
        EntityLifecycle stored = new EntityLifecycle(List.of(new EntityCreateInitialization("inverse:registration.race", "participants")));
        EntityLifecycle reloaded = new EntityLifecycle(List.of(new EntityCreateInitialization("inverse:registration.race", "participants")));

        assertThat(reloaded).isEqualTo(stored).hasSameHashCodeAs(stored);
    }

    /** Releasing copies the map too, so a released definition maps the same records as the draft. */
    @Test
    void releasedCopyOf_keepsTheMapOfAnInitialization() {
        BaseEntityDefinition draft = BaseEntityDefinition.builder().code("lap").name("Lap")
            .lifecycle(new EntityLifecycle(List.of(new EntityCreateInitialization("inverse:registration.race", "participants",
                Map.of("registration", "$id")))))
            .build();

        assertThat(BaseEntityDefinition.releasedCopyOf(draft).getLifecycle().getOnCreate().get(0).mapping())
            .containsEntry("registration", "$id");
    }
}
