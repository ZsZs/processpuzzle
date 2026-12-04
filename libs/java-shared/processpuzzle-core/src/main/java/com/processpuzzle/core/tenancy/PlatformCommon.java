package com.processpuzzle.core.tenancy;

/**
 * The common every organization is a member of, kept by the platform for reference data — the lookup lists all
 * organizations share, such as countries and mime types. Unlike a starter's common it is not derived from an installed
 * starter: every organization reads it, and only its own maintainers write it. Its shared types are seeded at startup.
 *
 * <p>See {@code docs/reference-data/reference-data-plan.md}.
 */
public final class PlatformCommon {

    /** The reserved organization key. */
    public static final String KEY = "platform-common";

    private PlatformCommon() {
    }
}
