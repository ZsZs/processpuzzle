package com.processpuzzle.rule.adapter.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PlatformRuleAccessTest {

    private OrganizationGuard guard;
    private PlatformRuleAccess access;

    @BeforeEach
    void setUp() {
        guard = mock(OrganizationGuard.class);
        access = new PlatformRuleAccess(guard);
    }

    @Test
    void asksForStaffWhenTheOrganizationIsThePlatforms() {
        access.require("_global");

        verify(guard).requirePlatformAdmin();
    }

    @Test
    void leavesATenantsOwnRulesToTheirUsualChecks() {
        access.require("demo");

        verifyNoInteractions(guard);
    }
}
