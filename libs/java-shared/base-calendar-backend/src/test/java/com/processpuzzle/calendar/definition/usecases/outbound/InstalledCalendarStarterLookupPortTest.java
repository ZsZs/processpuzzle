package com.processpuzzle.calendar.definition.usecases.outbound;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class InstalledCalendarStarterLookupPortTest {

    @Test
    void defaultsStarterToOrganizationLookupToNoOrganizations() {
        InstalledCalendarStarterLookupPort port = organization -> List.of("sail-race-control");

        assertThat(port.installedStarterIds("org-a")).containsExactly("sail-race-control");
        assertThat(port.organizationsUsingStarter("sail-race-control")).isEmpty();
    }
}