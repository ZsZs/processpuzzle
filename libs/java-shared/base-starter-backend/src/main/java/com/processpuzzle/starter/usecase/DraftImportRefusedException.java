package com.processpuzzle.starter.usecase;

/**
 * An import into the draft that wrote nothing, with the report that says why. The {@link Reason} picks the HTTP status:
 * a file over a size limit (413), unreleased work in the way (409), and everything else (422).
 */
public class DraftImportRefusedException extends RuntimeException {

    public enum Reason {
        INVALID, TOO_LARGE,
        /** The scope holds drafts or pending migration steps, and the caller did not ask to discard them. */
        PENDING_DRAFTS
    }

    private final transient DraftImportReport report;
    private final Reason reason;

    public DraftImportRefusedException(DraftImportReport report, Reason reason) {
        super(report.errors().isEmpty() ? "Import refused" : report.errors().getFirst().message());
        this.report = report;
        this.reason = reason;
    }

    public DraftImportReport getReport() {
        return report;
    }

    public Reason getReason() {
        return reason;
    }
}
