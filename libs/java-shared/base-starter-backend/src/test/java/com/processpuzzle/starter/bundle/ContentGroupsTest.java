package com.processpuzzle.starter.bundle;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.core.definition.DefinitionKinds;
import org.junit.jupiter.api.Test;

class ContentGroupsTest {

    @Test
    void modulesAndAppsAreGroupsOfTheirOwnKinds() {
        assertThat(ContentGroups.kindOf("modules")).contains(DefinitionKinds.MODULE);
        assertThat(ContentGroups.kindOf("apps")).contains(DefinitionKinds.APP);
    }

    @Test
    void translationsAndAssetsAreGroupsOfTheirOwnKinds() {
        assertThat(ContentGroups.kindOf("translations")).contains(DefinitionKinds.TRANSLATION);
        assertThat(ContentGroups.kindOf("assets")).contains(DefinitionKinds.ASSET);
    }

    @Test
    void chatsAreAGroupOfTheirOwnKind() {
        assertThat(ContentGroups.kindOf("chats")).contains(DefinitionKinds.CHAT);
    }

    @Test
    void everyKindOfAGroupFindsItsGroupBack() {
        for (String group : new String[] {"entities", "states", "rules", "calculations", "widgets", "chats", "documents",
                "workflows", "modules", "apps", "translations", "assets"}) {
            String kind = ContentGroups.kindOf(group).orElseThrow();
            assertThat(ContentGroups.groupOf(kind)).contains(group);
        }
    }

    @Test
    void aKindNoGroupCarriesHasNoGroup() {
        assertThat(ContentGroups.groupOf(DefinitionKinds.ARTIFACT)).isEmpty();
        assertThat(ContentGroups.groupOf("nonsense")).isEmpty();
    }

    @Test
    void eventsAreAGroupOfTheirOwn() {
        assertThat(ContentGroups.groupOf(DefinitionKinds.EVENT)).contains("events");
        assertThat(ContentGroups.kindOf("events")).contains(DefinitionKinds.EVENT);
    }

    @Test
    void recognitionProfilesAreAGroupOfTheirOwnKind() {
        assertThat(ContentGroups.kindOf("recognitionProfiles")).contains(DefinitionKinds.RECOGNITION_PROFILE);
        assertThat(ContentGroups.groupOf(DefinitionKinds.RECOGNITION_PROFILE)).contains("recognitionProfiles");
    }

    @Test
    void anUnknownGroupHasNoKind() {
        assertThat(ContentGroups.kindOf("themes")).isEmpty();
    }

    @Test
    void calendarDefinitionsAreAStarterOwnedGroupRatherThanATenantDefinitionKind() {
        assertThat(ContentGroups.CALENDAR_DEFINITIONS).isEqualTo("calendarDefinitions");
        assertThat(ContentGroups.kindOf(ContentGroups.CALENDAR_DEFINITIONS)).isEmpty();
    }
}
