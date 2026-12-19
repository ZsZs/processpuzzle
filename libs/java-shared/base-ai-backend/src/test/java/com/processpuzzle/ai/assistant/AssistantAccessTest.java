package com.processpuzzle.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AssistantAccessTest {

    @Test
    void theDefaultRolesAreEmpty() {
        AssistantAccess access = new AssistantAccess() {
            @Override
            public String currentOrganization() {
                return "acme";
            }

            @Override
            public boolean mayDesign() {
                return false;
            }

            @Override
            public String principal() {
                return "Ada";
            }

            @Override
            public String subject() {
                return "ada-subject";
            }
        };

        assertThat(access.roles()).isEmpty();
    }
}
