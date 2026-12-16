package com.processpuzzle.orgadmin.usecases.inbound.exception;

/** A setting the organization asked for is not one the platform can honour, such as an unknown time zone. */
public class InvalidOrganizationSettingsException extends RuntimeException {

    public InvalidOrganizationSettingsException(String message) {
        super(message);
    }
}
