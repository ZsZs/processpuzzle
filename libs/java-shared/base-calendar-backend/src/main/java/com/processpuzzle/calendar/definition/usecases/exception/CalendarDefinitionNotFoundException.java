package com.processpuzzle.calendar.definition.usecases.exception;

public class CalendarDefinitionNotFoundException extends RuntimeException {

    public CalendarDefinitionNotFoundException(String orgKey, String definitionKey) {
        this("organization", orgKey, definitionKey);
    }

    public CalendarDefinitionNotFoundException(String ownerType, String ownerId, String definitionKey) {
        super("Calendar definition '%s' not found for %s '%s'".formatted(definitionKey, ownerType, ownerId));
    }
}
