package com.processpuzzle.rule.domain;

import com.processpuzzle.core.tenancy.PlatformOrganization;

/**
 * The reserved organization that owns the platform's own rules — the conventions the designers apply to every tenant's
 * definitions (see {@code docs/platform-rules-plan.md}).
 *
 * <p>A rule stored under {@link #ORG_KEY} is evaluated <em>in addition to</em> the rules of the organization being
 * checked. No tenant owns, sees or changes it: the key cannot be a real organization's, because an organization key
 * is lowercase letters, digits and hyphens, and the underscore is none of them. Only ProcessPuzzle staff may reach the
 * rules themselves, which {@code RuleEndpoint} enforces; everyone else meets them only as the violations they raise.
 */
public final class PlatformRules {

    /** The organization key the platform's rules are stored under. */
    public static final String ORG_KEY = PlatformOrganization.KEY;

    private PlatformRules() {
    }

    /** Whether {@code orgKey} is the platform's reserved organization rather than a tenant. */
    public static boolean isPlatform(String orgKey) {
        return PlatformOrganization.isPlatform(orgKey);
    }
}
