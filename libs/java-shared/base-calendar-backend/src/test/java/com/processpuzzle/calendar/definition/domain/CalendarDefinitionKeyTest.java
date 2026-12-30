package com.processpuzzle.calendar.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.core.definition.Channel;
import org.junit.jupiter.api.Test;

class CalendarDefinitionKeyTest {

    @Test
    void scopesStarterKeysAndKeepsOrganizationCompatibility() {
        CalendarDefinitionKey organization = new CalendarDefinitionKey("org-1", "public-events", Channel.DRAFT);
        CalendarDefinitionKey sameOrganization = new CalendarDefinitionKey(
                CalendarDefinitionOwnerScope.ORG, "org-1", "public-events", Channel.DRAFT);
        CalendarDefinitionKey starter = CalendarDefinitionKey.forStarter(
                "sail-race-control", "public-events", Channel.DRAFT);

        assertThat(organization).isEqualTo(sameOrganization);
        assertThat(organization.hashCode()).isEqualTo(sameOrganization.hashCode());
        assertThat(organization.getOwnerKey()).isEqualTo("org-1");
        assertThat(starter.getOwnerKey()).isEqualTo(CalendarDefinitionOwnerScope.STARTER.storageKey("sail-race-control"));
        assertThat(starter).isNotEqualTo(organization);
        assertThat(organization.toString()).isEqualTo("org-1/public-events/DRAFT");
    }

    @Test
    void equalityHandlesIdentityOtherTypesAndDifferentChannels() {
        CalendarDefinitionKey key = new CalendarDefinitionKey("org-1", "team-calendar", Channel.DRAFT);

        assertThat(key).isEqualTo(key);
        assertThat(key).isNotEqualTo(new Object());
        assertThat(key).isNotEqualTo(new CalendarDefinitionKey("org-1", "team-calendar", Channel.RELEASED));
        assertThat(key).isNotEqualTo(new CalendarDefinitionKey("org-2", "team-calendar", Channel.DRAFT));

        CalendarDefinitionKey mutable = new CalendarDefinitionKey();
        mutable.setOwnerKey("org-1");
        mutable.setDefinitionKey("team-calendar");
        mutable.setChannel(Channel.DRAFT);
        assertThat(mutable).isEqualTo(key);
        assertThat(mutable.getDefinitionKey()).isEqualTo("team-calendar");
        assertThat(mutable.getChannel()).isEqualTo(Channel.DRAFT);
    }
}