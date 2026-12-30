package com.processpuzzle.calendar.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.processpuzzle.calendar.definition.usecases.exception.AmbiguousCalendarDefinitionException;
import com.processpuzzle.calendar.definition.usecases.exception.CalendarDefinitionAccessDeniedException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CalendarApiExceptionHandlerTest {

    private final CalendarApiExceptionHandler handler = new CalendarApiExceptionHandler();

    @Test
    void mapsStarterDefinitionConflictsAndAccessDenialToTheirHttpStatuses() {
        assertThat(handler.handleDefinitionConflict(new AmbiguousCalendarDefinitionException("public-events"))
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(handler.handleDefinitionAccessDenied(new CalendarDefinitionAccessDeniedException())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}