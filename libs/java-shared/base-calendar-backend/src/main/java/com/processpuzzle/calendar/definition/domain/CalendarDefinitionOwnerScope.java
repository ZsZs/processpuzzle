package com.processpuzzle.calendar.definition.domain;

/** The catalog that owns a calendar definition. */
public enum CalendarDefinitionOwnerScope {
    ORG,
    STARTER;

    private static final String STARTER_OWNER_PREFIX = "__starter__:";

    /** The stable legacy-column value used as the persisted key for an owner. */
    public String storageKey(String ownerId) {
        return this == STARTER ? STARTER_OWNER_PREFIX + ownerId : ownerId;
    }

    public static CalendarDefinitionOwnerScope fromStorageKey(String storageKey) {
        return storageKey != null && storageKey.startsWith(STARTER_OWNER_PREFIX) ? STARTER : ORG;
    }

    public static String ownerIdFromStorageKey(String storageKey) {
        return fromStorageKey(storageKey) == STARTER ? storageKey.substring(STARTER_OWNER_PREFIX.length()) : storageKey;
    }
}