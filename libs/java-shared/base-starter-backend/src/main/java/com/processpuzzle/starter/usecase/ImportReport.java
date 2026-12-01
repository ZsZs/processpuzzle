package com.processpuzzle.starter.usecase;

import java.util.List;

/**
 * What an import did, or would do, or why it was refused.
 *
 * @param starterId null when the bundle was refused before its manifest could be read
 * @param warnings  what was not done for want of a place, such as a module installed but not mounted; never a refusal
 * @param exportDifferences what the export of the installed definitions would not reproduce, when the import was asked to
 *                        check it (the publish gate, design §12.10, 4): each names the file and what differs; never a refusal
 */
public record ImportReport(boolean dryRun, Status status, String starterId, String version,
                           List<Item> items, List<Error> errors, List<String> warnings,
                           List<Error> exportDifferences) {

    /** The kind of an item that is a module mounted into, or taken out of, the application — not a definition. */
    public static final String MOUNT = "mount";

    /** The kind of an item that is a seed record created in the organization — instance data, not a definition. */
    public static final String RECORD = "record";

    public enum Status {
        APPLIED, WOULD_APPLY, REJECTED
    }

    /**
     * CREATE — new; UPDATE — existed before and the starter brings it again; DELETE — existed before
     * and the starter does not bring it. A starter replaces what the organization had, so an UPDATE
     * is a delete and a create underneath.
     */
    public enum Action {
        CREATE, UPDATE, DELETE,
        /** Exists already, and the organization's version is kept: a domain starter never replaces a definition. */
        KEEP
    }

    public record Item(String kind, String key, Action action) {
    }

    /** @param file the offending path inside the bundle, or null */
    public record Error(String file, String message) {
    }

    public ImportReport {
        items = items == null ? List.of() : List.copyOf(items);
        errors = errors == null ? List.of() : List.copyOf(errors);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        exportDifferences = exportDifferences == null ? List.of() : List.copyOf(exportDifferences);
    }

    public ImportReport(boolean dryRun, Status status, String starterId, String version, List<Item> items, List<Error> errors,
                        List<String> warnings) {
        this(dryRun, status, starterId, version, items, errors, warnings, List.of());
    }

    public ImportReport(boolean dryRun, Status status, String starterId, String version, List<Item> items, List<Error> errors) {
        this(dryRun, status, starterId, version, items, errors, List.of());
    }

    public static ImportReport rejected(boolean dryRun, String starterId, String version, List<Error> errors) {
        return new ImportReport(dryRun, Status.REJECTED, starterId, version, List.of(), errors);
    }

    public long created() {
        return count(Action.CREATE);
    }

    public long updated() {
        return count(Action.UPDATE);
    }

    public long deleted() {
        return count(Action.DELETE);
    }

    private long count(Action action) {
        return items.stream().filter(item -> item.action() == action).count();
    }
}
