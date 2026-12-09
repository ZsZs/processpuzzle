package com.processpuzzle.baseentity.instances.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityAttributeView.ValueKindView;
import com.processpuzzle.baseentity.instances.usecases.outbound.EntityDefinitionView;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CreationTimesTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final EntityAttributeView REGISTERED = new EntityAttributeView(
        "registrationTime", ValueKindView.DATE_TIME, false, false, null, false, false, false, false, null, true);
    private static final EntityAttributeView NAME = new EntityAttributeView("name", ValueKindView.TEXT, false, false, null, true);
    private static final EntityDefinitionView DEFINITION = new EntityDefinitionView("registration", false, List.of(NAME, REGISTERED));

    @Test
    void createSetsTheServerTimeWhateverTheClientSent() {
        Map<String, Object> stamped = CreationTimes.stamp(DEFINITION, Map.of("name", "Blue", "registrationTime", "1999-01-01T00:00:00Z"), NOW);

        assertThat(stamped).containsEntry("registrationTime", "2026-12-09T10:00:00Z").containsEntry("name", "Blue");
    }

    @Test
    void updateKeepsTheStoredTimeEvenWhenTheClientSendsAnother() {
        Map<String, Object> stored = Map.of("name", "Blue", "registrationTime", "2026-12-09T10:00:00Z");

        Map<String, Object> effective = CreationTimes.keepStored(DEFINITION, stored, new HashMap<>(Map.of("name", "Red", "registrationTime", "2030-01-01T00:00:00Z")));

        assertThat(effective).containsEntry("registrationTime", "2026-12-09T10:00:00Z").containsEntry("name", "Red");
    }

    @Test
    void updateRemovesTheTimeWhenNoneWasStored() {
        Map<String, Object> effective = CreationTimes.keepStored(DEFINITION, Map.of("name", "Blue"), new HashMap<>(Map.of("name", "Blue", "registrationTime", "2030-01-01T00:00:00Z")));

        assertThat(effective).doesNotContainKey("registrationTime");
    }

    @Test
    void definitionsWithoutACreationTimeAreUntouched() {
        EntityDefinitionView plain = new EntityDefinitionView("plain", false, List.of(NAME));
        Map<String, Object> payload = Map.of("name", "Blue");

        assertThat(CreationTimes.stamp(plain, payload, NOW)).isEqualTo(payload);
        assertThat(CreationTimes.keepStored(plain, Map.of("name", "Old"), new HashMap<>(payload))).isEqualTo(payload);
    }
}
