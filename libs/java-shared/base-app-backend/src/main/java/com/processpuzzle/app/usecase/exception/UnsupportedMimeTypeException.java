package com.processpuzzle.app.usecase.exception;

/** An app asset whose media type is not on the platform's list of accepted types. Answered 415. */
public class UnsupportedMimeTypeException extends RuntimeException {

    public UnsupportedMimeTypeException(String mimeType) {
        super("'" + mimeType + "' is not an accepted media type for an app asset.");
    }
}
