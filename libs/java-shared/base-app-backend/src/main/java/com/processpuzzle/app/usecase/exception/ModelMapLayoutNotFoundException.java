package com.processpuzzle.app.usecase.exception;

/** The view has never been arranged in this organization. Surfaced as 404, which the designer reads as "place automatically". */
public class ModelMapLayoutNotFoundException extends RuntimeException {

    public ModelMapLayoutNotFoundException(String orgKey, String view) {
        super("Model map layout not found: " + orgKey + "/" + view);
    }
}
