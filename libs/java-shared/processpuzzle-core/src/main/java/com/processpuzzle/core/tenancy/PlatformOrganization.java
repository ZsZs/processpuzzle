package com.processpuzzle.core.tenancy;

/**
 * The reserved organization that owns ProcessPuzzle's own definitions — the platform's rules, for one — as opposed to a
 * tenant's. Lives in the core because the security policy and every feature need to recognise it, and no feature may
 * reach into another feature's internals to ask.
 *
 * <p>The key cannot be a real organization's: an organization key is lowercase letters, digits and hyphens, and the
 * underscore is none of them. Only platform staff may write to it; see {@link OrganizationAccessPolicy}.
 */
public final class PlatformOrganization {

    /** The organization key the platform's own definitions are stored under. */
    public static final String KEY = "_global";

    private PlatformOrganization() {
    }

    /** Whether {@code orgKey} is the platform's reserved organization rather than a tenant. */
    public static boolean isPlatform(String orgKey) {
        return KEY.equals(orgKey);
    }
}
