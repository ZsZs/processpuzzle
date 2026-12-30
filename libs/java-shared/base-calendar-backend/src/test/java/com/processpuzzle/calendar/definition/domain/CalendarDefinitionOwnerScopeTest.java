package com.processpuzzle.calendar.definition.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CalendarDefinitionOwnerScopeTest {

    @Test
    void encodesAndDecodesBothOwnerScopes() {
        String organizationKey = CalendarDefinitionOwnerScope.ORG.storageKey("org-1");
        String starterKey = CalendarDefinitionOwnerScope.STARTER.storageKey("sail-race-control");

        assertThat(organizationKey).isEqualTo("org-1");
        assertThat(starterKey).isEqualTo("__starter__:sail-race-control");
        assertThat(CalendarDefinitionOwnerScope.fromStorageKey(organizationKey)).isEqualTo(CalendarDefinitionOwnerScope.ORG);
        assertThat(CalendarDefinitionOwnerScope.fromStorageKey(starterKey)).isEqualTo(CalendarDefinitionOwnerScope.STARTER);
        assertThat(CalendarDefinitionOwnerScope.fromStorageKey(null)).isEqualTo(CalendarDefinitionOwnerScope.ORG);
        assertThat(CalendarDefinitionOwnerScope.ownerIdFromStorageKey(organizationKey)).isEqualTo("org-1");
        assertThat(CalendarDefinitionOwnerScope.ownerIdFromStorageKey(starterKey)).isEqualTo("sail-race-control");
    }
}