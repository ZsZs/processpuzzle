package com.processpuzzle.calendar.entry.usecases.exception;

import java.util.List;

/** A derived entry's field is set by the event subscription that writes it, so a person may not change it (§15.3). */
public class MappedFieldReadOnlyException extends RuntimeException {

    private final List<String> fields;

    public MappedFieldReadOnlyException(List<String> fields) {
        super("These fields are set by the event that writes this entry and cannot be changed by hand: "
                + String.join(", ", fields));
        this.fields = List.copyOf(fields);
    }

    public List<String> getFields() {
        return fields;
    }
}
