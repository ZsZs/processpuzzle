package com.processpuzzle.starter.usecase;

import java.util.List;

/**
 * What an upgrade did, or would do, or why it was refused. The definitions are written as drafts: the organization's
 * administrator reviews them and releases.
 *
 * @param fromVersion  the version the organization had installed; null when the starter is not installed
 * @param skippedKinds kinds the bundle brings that cannot be upgraded definition by definition yet; left as they are
 * @param migrationSteps the steps the bundle's migration brought, queued to run with the next release
 * @param warnings changes that remain in the application's draft until it is released
 */
public record UpgradeReport(boolean dryRun, Status status, String starterId, String fromVersion, String toVersion,
                            List<Item> items, List<String> skippedKinds, List<ImportReport.Error> errors,
                            List<MigrationStepInfo> migrationSteps, List<String> warnings) {

    public enum Status {
        APPLIED, WOULD_APPLY, REJECTED
    }

    /**
     * ADD — new in the bundle. REPLACE — in the bundle and untouched in the organization. ADOPT — a common definition
     * already matches the bundle, so only its provenance is refreshed. REMOVE — dropped from the
     * bundle and untouched. KEEP_CUSTOMIZED — the organization changed it (or made it itself): its version wins.
     * KEEP_DELETED — the organization deleted it; it is not brought back. KEEP_IN_USE — dropped from the bundle, but
     * something still depends on it. UNEXPORTED_EDIT — a common's definition was changed in the common's organization
     * and the bundle does not carry the change: the rollout is refused unless forced.
     */
    public enum Action {
        ADD, REPLACE, ADOPT, REMOVE, KEEP_CUSTOMIZED, KEEP_DELETED, KEEP_IN_USE, UNEXPORTED_EDIT
    }

    /** @param note why a definition was kept, when there is something to say; otherwise null */
    public record Item(String kind, String key, Action action, String note) {
    }

    /**
     * A migration step the upgrade queued for the organization's next release, which runs it on the existing objects.
     *
     * @param subject the part of the definition the step is about — an attribute's code — or null
     */
    public record MigrationStepInfo(String kind, String key, String operation, String subject) {
    }

    public UpgradeReport {
        items = items == null ? List.of() : List.copyOf(items);
        skippedKinds = skippedKinds == null ? List.of() : List.copyOf(skippedKinds);
        errors = errors == null ? List.of() : List.copyOf(errors);
        migrationSteps = migrationSteps == null ? List.of() : List.copyOf(migrationSteps);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public UpgradeReport(boolean dryRun, Status status, String starterId, String fromVersion, String toVersion,
                         List<Item> items, List<String> skippedKinds, List<ImportReport.Error> errors,
                         List<MigrationStepInfo> migrationSteps) {
        this(dryRun, status, starterId, fromVersion, toVersion, items, skippedKinds, errors, migrationSteps, List.of());
    }

    public UpgradeReport(boolean dryRun, Status status, String starterId, String fromVersion, String toVersion,
                         List<Item> items, List<String> skippedKinds, List<ImportReport.Error> errors) {
        this(dryRun, status, starterId, fromVersion, toVersion, items, skippedKinds, errors, List.of(), List.of());
    }

    public static UpgradeReport rejected(boolean dryRun, String starterId, String fromVersion, String toVersion,
                                         List<ImportReport.Error> errors) {
        return new UpgradeReport(dryRun, Status.REJECTED, starterId, fromVersion, toVersion, List.of(), List.of(), errors);
    }

    public long count(Action action) {
        return items.stream().filter(item -> item.action() == action).count();
    }
}
