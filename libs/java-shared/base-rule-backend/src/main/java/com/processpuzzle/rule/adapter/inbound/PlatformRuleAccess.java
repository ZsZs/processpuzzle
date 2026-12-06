package com.processpuzzle.rule.adapter.inbound;

import com.processpuzzle.core.tenancy.OrganizationGuard;
import com.processpuzzle.rule.domain.PlatformRules;
import org.springframework.stereotype.Component;

/**
 * Keeps the platform's rules ({@link PlatformRules}) to ProcessPuzzle staff.
 *
 * <p>Every rule endpoint takes its organization from the URL, so {@code /organizations/_global/rules} is an address
 * anyone can type. A tenant's own rules sit behind whatever each deployment decides about tenant access; the
 * platform's never do, and an unauthenticated caller is no exception — {@code requirePlatformAdmin} refuses it where
 * the tenant checks let it through. Hiding is otherwise structural: a tenant's list, export and release query by its
 * own key and so never meet a platform row.
 */
@Component
public class PlatformRuleAccess {

    private final OrganizationGuard guard;

    public PlatformRuleAccess(OrganizationGuard guard) {
        this.guard = guard;
    }

    /** Rejects the call with 403 when {@code orgKey} is the platform's and the caller is not staff. */
    public void require(String orgKey) {
        if (PlatformRules.isPlatform(orgKey)) {
            guard.requirePlatformAdmin();
        }
    }
}
