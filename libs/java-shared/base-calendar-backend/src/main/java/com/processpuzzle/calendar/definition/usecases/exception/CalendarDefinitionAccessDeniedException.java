package com.processpuzzle.calendar.definition.usecases.exception;

/** The caller is not allowed to manage starter-owned calendar definitions. */
public class CalendarDefinitionAccessDeniedException extends RuntimeException {

    public CalendarDefinitionAccessDeniedException() {
        super("Only platform maintainers may manage starter calendar definitions");
    }
}