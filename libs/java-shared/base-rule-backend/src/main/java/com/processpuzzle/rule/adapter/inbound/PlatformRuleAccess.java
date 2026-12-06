package com.processpuzzle.rule.adapter.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.rule.domain.PlatformRules;
import org.springframework.stereotype.Component;

/**
 * Keeps <em>writing</em> the platform's rules ({@link PlatformRules}) to ProcessPuzzle staff.
 *
 * <p>Reading is open: the designers' forms apply the platform's rules to every tenant's definitions, so each form loads
 * them as it loads its own organization's. What a tenant cannot do is create, change, import or delete one. Every rule
 * endpoint takes its organization from the URL, so {@code /organizations/_global/rules} is an address anyone can
 * type; an unauthenticated caller is refused here too, where the tenant checks would let it through.
 */
@Component
public class PlatformRuleAccess {

    private final OrganizationGuard guard;

    public PlatformRuleAccess(OrganizationGuard guard) {
        this.guard = guard;
    }

    /** Rejects a write with 403 when {@code orgKey} is the platform's and the caller is not staff. */
    public void require(String orgKey) {
        if (PlatformRules.isPlatform(orgKey)) {
            guard.requirePlatformAdmin();
        }
    }
}
