package com.processpuzzle.baseentity.adapter.inbound;

import com.processpuzzle.baseentity.instances.usecases.inbound.LoadRecordsUseCase;

/** A records import in which a record was refused: nothing was kept, and the report says what happened to every record. */
public class RecordsRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient LoadRecordsUseCase.Mode mode;
    private final transient LoadRecordsUseCase.Report report;

    public RecordsRefusedException(LoadRecordsUseCase.Mode mode, LoadRecordsUseCase.Report report) {
        super(report.count(LoadRecordsUseCase.Action.REJECTED) + " record(s) were refused; nothing was imported");
        this.mode = mode;
        this.report = report;
    }

    public LoadRecordsUseCase.Mode getMode() {
        return mode;
    }

    public LoadRecordsUseCase.Report getReport() {
        return report;
    }
}
