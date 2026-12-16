package com.processpuzzle.baseentity.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class EntityLifecycleTest {

    /** A reloaded definition must compare equal to the one stored, or every load looks like a change. */
    @Test
    void aLifecycleWithTheSameInitializationsIsEqual() {
        EntityLifecycle stored = new EntityLifecycle(List.of(new EntityCreateInitialization("inverse:registration.race", "participants")));
        EntityLifecycle reloaded = new EntityLifecycle(List.of(new EntityCreateInitialization("inverse:registration.race", "participants")));

        assertThat(reloaded).isEqualTo(stored).hasSameHashCodeAs(stored);
    }
}
