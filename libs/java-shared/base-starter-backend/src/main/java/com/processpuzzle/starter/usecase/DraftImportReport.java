package com.processpuzzle.starter.usecase;

import java.util.List;

/**
 * What an import of definitions into the draft did, or would do, or why it was refused (design §12.5).
 *
 * @param scope           {@code organization}, or {@code starter:<id>}
 * @param items           what happens to each definition of the file and of the scope
 * @param pendingDrafts   unreleased work in the scope: what refused the import, or what it discarded
 * @param releaseProblems what the next release would find on the result, as the pending steps leave the data; only a
 *                        dry run computes them
 * @param migrationSteps  how many steps the file queued for the next release
 * @param warnings        what was left alone for want of a place, never a refusal
 */
public record DraftImportReport(boolean dryRun, Status status, String scope, List<Item> items, List<Pending> pendingDrafts,
                                List<Problem> releaseProblems, int migrationSteps, List<ImportReport.Error> errors,
                                List<String> warnings) {

    public enum Status {
        APPLIED, WOULD_APPLY, REJECTED
    }

    /**
     * ADD — new, as a draft. REPLACE — differs; its draft is replaced by the file's. UNCHANGED — the same; no draft.
     * REMOVE — in the scope but not in the file; removed as a draft, which the next release carries out. KEEP_IN_USE —
     * not in the file, but something still depends on it.
     */
    public enum Action {
        ADD, REPLACE, UNCHANGED, REMOVE, KEEP_IN_USE
    }

    /** @param note why a definition was kept, or null */
    public record Item(String kind, String key, Action action, String note) {
    }

    /** @param change {@code ADDED}, {@code CHANGED} or {@code REMOVED}: what releasing it would do */
    public record Pending(String kind, String key, String change) {
    }

    /** @param severity {@code ERROR} or {@code WARNING}; @param key and @param subject may be null */
    public record Problem(String severity, String kind, String key, String subject, String message) {
    }

    public DraftImportReport {
        items = items == null ? List.of() : List.copyOf(items);
        pendingDrafts = pendingDrafts == null ? List.of() : List.copyOf(pendingDrafts);
        releaseProblems = releaseProblems == null ? List.of() : List.copyOf(releaseProblems);
        errors = errors == null ? List.of() : List.copyOf(errors);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public static DraftImportReport rejected(boolean dryRun, String scope, List<ImportReport.Error> errors,
                                             List<Pending> pendingDrafts) {
        return new DraftImportReport(dryRun, Status.REJECTED, scope, List.of(), pendingDrafts, List.of(), 0, errors, List.of());
    }
}
