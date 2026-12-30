package com.processpuzzle.calendar.definition.usecases.exception;

/** More than one installed starter defines the same calendar key for an organization. */
public class AmbiguousCalendarDefinitionException extends RuntimeException {

    public AmbiguousCalendarDefinitionException(String definitionKey) {
        super("More than one installed starter defines calendar '%s'".formatted(definitionKey));
    }
}