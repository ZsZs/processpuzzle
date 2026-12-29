package com.processpuzzle.calendar.definition.usecases.exception;

/** A tenant cannot create or edit a definition key owned by one of its installed starters. */
public class CalendarDefinitionOwnerConflictException extends RuntimeException {

    public CalendarDefinitionOwnerConflictException(String definitionKey) {
        super("Calendar '%s' is owned by an installed starter".formatted(definitionKey));
    }
}