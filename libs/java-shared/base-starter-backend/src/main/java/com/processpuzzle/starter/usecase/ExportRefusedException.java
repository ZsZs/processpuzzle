package com.processpuzzle.starter.usecase;

/** An export that cannot be made, and why: a scope that does not exist, a starter of a kind that cannot be exported. */
public class ExportRefusedException extends RuntimeException {

    private final String code;

    public ExportRefusedException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** A stable identifier for the client, such as {@code export.bad-scope}. */
    public String getCode() {
        return code;
    }
}
