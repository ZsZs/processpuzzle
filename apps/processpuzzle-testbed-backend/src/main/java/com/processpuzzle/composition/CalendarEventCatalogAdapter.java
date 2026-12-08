package com.processpuzzle.composition;

import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort;
import com.processpuzzle.event.usecase.DeclaredParameter;
import com.processpuzzle.event.usecase.FindEventDefinition;
import com.processpuzzle.event.usecase.ReleasedEvent;
import com.processpuzzle.shared.event.CatalogEventKind;
import com.processpuzzle.shared.event.EventParameterType;
import com.processpuzzle.shared.event.OccurredParameter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Answers base-calendar's questions about the events a calendar subscribes to, from base-event's released catalog,
 * through the {@code event :: usecase} types only. Neither library names the other; the testbed composition root is
 * where both are known, as for base-workflow's {@link EventCatalogAdapter}.
 */
@Component
public class CalendarEventCatalogAdapter implements CalendarEventCatalogPort {

    private final FindEventDefinition findEventDefinition;

    public CalendarEventCatalogAdapter(FindEventDefinition findEventDefinition) {
        this.findEventDefinition = findEventDefinition;
    }

    @Override
    public Optional<CatalogEvent> releasedEvent(String orgKey, String eventId) {
        return findEventDefinition.releasedEvent(orgKey, eventId).map(CalendarEventCatalogAdapter::catalogEvent);
    }

    private static CatalogEvent catalogEvent(ReleasedEvent released) {
        boolean system = released.kind() == CatalogEventKind.SYSTEM;
        Map<String, EventParameterType> parameters = new LinkedHashMap<>();
        if (system) {
            // A SYSTEM event carries its subject without declaring it.
            parameters.put(OccurredParameter.SUBJECT, EventParameterType.ENTITY_REF);
        }
        for (DeclaredParameter parameter : released.parameters()) {
            if (parameter.name() != null && parameter.type() != null) {
                parameters.put(parameter.name(), parameter.type());
            }
        }
        return new CatalogEvent(released.subjectType(), system, parameters);
    }
}
