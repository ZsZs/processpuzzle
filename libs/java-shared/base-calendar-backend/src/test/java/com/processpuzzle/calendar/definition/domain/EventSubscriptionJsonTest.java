package com.processpuzzle.calendar.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The subscription JSON that the database stores must read back. A derived getter such as {@code isParameter()} would
 * otherwise be written as a property the record cannot read again.
 */
class EventSubscriptionJsonTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void aMappingWritesOnlyItsComponents() throws Exception {
        JsonNode node = json.readTree(json.writeValueAsString(new EventSubscription.Mapping("title", null)));

        assertThat(node.fieldNames()).toIterable().containsExactlyInAnyOrder("param", "literal");
    }

    @Test
    void aSubscriptionReadsBackAfterBeingStored() throws Exception {
        EventSubscription subscription = new EventSubscription("race-announced", "sailrc-race-announced",
                EventSubscription.Action.UPSERT,
                new EventSubscription.EntryTemplate(EventSubscription.EntryKindName.TIMED,
                        new EventSubscription.Mapping("title", null),
                        new EventSubscription.Mapping("fromDate", null),
                        new EventSubscription.Mapping("toDate", null),
                        new EventSubscription.Mapping(null, "race"),
                        null, true),
                null);

        String stored = json.writeValueAsString(java.util.List.of(subscription));
        EventSubscription[] restored = json.readValue(stored, EventSubscription[].class);

        assertThat(restored).containsExactly(subscription);
    }
}
