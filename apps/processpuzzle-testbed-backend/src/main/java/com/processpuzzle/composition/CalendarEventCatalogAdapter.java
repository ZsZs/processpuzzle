package com.processpuzzle.composition;

import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort;
import com.processpuzzle.event.domain.EventDefinition;
import com.processpuzzle.event.domain.EventKind;
import com.processpuzzle.event.domain.EventParameter;
import com.processpuzzle.event.usecase.FindEventDefinition;
import com.processpuzzle.shared.event.EventParameterType;
import com.processpuzzle.shared.event.OccurredParameter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Answers base-calendar's questions about the events a calendar subscribes to, from base-event's released catalog.
 * Neither library names the other; the testbed composition root is where both are known, as for base-workflow's
 * {@link EventCatalogAdapter}.
 */
@Component
public class CalendarEventCatalogAdapter implements CalendarEventCatalogPort {

    private final FindEventDefinition findEventDefinition;

    public CalendarEventCatalogAdapter(FindEventDefinition findEventDefinition) {
        this.findEventDefinition = findEventDefinition;
    }

    @Override
    public Optional<CatalogEvent> releasedEvent(String orgKey, String eventId) {
        return findEventDefinition.released(orgKey, eventId).map(CalendarEventCatalogAdapter::catalogEvent);
    }

    private static CatalogEvent catalogEvent(EventDefinition definition) {
        boolean system = definition.getKind() == EventKind.SYSTEM;
        Map<String, EventParameterType> parameters = new LinkedHashMap<>();
        if (system) {
            // A SYSTEM event carries its subject without declaring it.
            parameters.put(OccurredParameter.SUBJECT, EventParameterType.ENTITY_REF);
        }
        for (EventParameter parameter : definition.getParameters()) {
            if (parameter.getName() != null && parameter.getType() != null) {
                parameters.put(parameter.getName(), parameter.getType());
            }
        }
        return new CatalogEvent(definition.getSubjectType(), system, parameters);
    }
}
