package com.processpuzzle.calendar.definition.usecases.outbound;

import com.processpuzzle.shared.event.EventParameterType;
import java.util.Map;
import java.util.Optional;

/**
 * The released event catalog as an event subscription needs it: whether an event exists, what subject it is about and
 * which parameters it declares. The host application adapts base-event; this module does not know it.
 *
 * <p>A host that supplies no adapter gets no check, so a calendar can still be saved; the subscriptions then fail
 * quietly at run time instead of at release.
 */
public interface CalendarEventCatalogPort {

    /**
     * @param subjectType the entity definition code a SYSTEM event is about; null for a MESSAGE or SIGNAL event
     * @param system      whether the event is a platform fact rather than one a workflow throws
     * @param parameters  the declared parameters by name, with their types
     */
    record CatalogEvent(String subjectType, boolean system, Map<String, EventParameterType> parameters) {
    }

    /** @return the released event of that id, or empty when the organization released none */
    Optional<CatalogEvent> releasedEvent(String orgKey, String eventId);
}
