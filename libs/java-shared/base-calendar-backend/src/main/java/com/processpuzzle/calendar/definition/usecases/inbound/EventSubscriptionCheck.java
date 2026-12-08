package com.processpuzzle.calendar.definition.usecases.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.EventSubscription.EntryTemplate;
import com.processpuzzle.calendar.definition.domain.EventSubscription.Mapping;
import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort;
import com.processpuzzle.calendar.definition.usecases.outbound.CalendarEventCatalogPort.CatalogEvent;
import com.processpuzzle.shared.event.EventParameterType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Checks a calendar's event subscriptions against the released event catalog when the calendar is saved or released
 * (docs/calendar/base-calendar-design-plan.md §15.4): every subscribed event exists, every mapped parameter is one it
 * declares, the time fields take a value a time can be read from, and no subscription listens to the entries this
 * module writes, which would run forever.
 */
@Component
public class EventSubscriptionCheck {

    /** The subject of the entries a subscription writes; an event about it would trigger the calendar itself. */
    static final String CALENDAR_ENTRY = "calendar-entry";

    private static final List<EventParameterType> TIME_TYPES = List.of(EventParameterType.STRING,
            EventParameterType.DATE);

    private final ObjectProvider<CalendarEventCatalogPort> catalog;

    public EventSubscriptionCheck(ObjectProvider<CalendarEventCatalogPort> catalog) {
        this.catalog = catalog;
    }

    /** @return the problems, empty when every subscription can run against the catalog */
    public List<String> violations(String orgKey, CalendarDefinition definition) {
        CalendarEventCatalogPort port = catalog.getIfUnique();
        if (port == null || definition.getEventSubscriptions().isEmpty()) {
            return List.of();
        }
        List<String> violations = new ArrayList<>();
        for (EventSubscription subscription : definition.getEventSubscriptions()) {
            if (subscription != null && subscription.event() != null) {
                check(port, orgKey, subscription, violations);
            }
        }
        return violations;
    }

    private static void check(CalendarEventCatalogPort port, String orgKey, EventSubscription subscription,
                              List<String> violations) {
        Optional<CatalogEvent> event = port.releasedEvent(orgKey, subscription.event());
        if (event.isEmpty()) {
            violations.add("subscription '%s' names event '%s', which the released catalog does not define"
                    .formatted(subscription.id(), subscription.event()));
            return;
        }
        if (subscription.action() != EventSubscription.Action.UPSERT) {
            return;
        }
        CatalogEvent catalogEvent = event.get();
        if (CALENDAR_ENTRY.equals(catalogEvent.subjectType())) {
            violations.add(("subscription '%s' listens to '%s', the entries this calendar writes; a calendar cannot react "
                    + "to itself").formatted(subscription.id(), subscription.event()));
        }
        EntryTemplate entry = subscription.entry();
        if (entry == null) {
            return;
        }
        // Arrays.asList, not List.of: an omitted optional field is null here.
        for (Mapping mapping : Arrays.asList(entry.title(), entry.location(), entry.category())) {
            checkParameter(subscription, catalogEvent, mapping, null, violations);
        }
        checkParameter(subscription, catalogEvent, entry.start(), TIME_TYPES, violations);
        checkParameter(subscription, catalogEvent, entry.end(), TIME_TYPES, violations);
    }

    private static void checkParameter(EventSubscription subscription, CatalogEvent event, Mapping mapping,
                                       List<EventParameterType> allowedTypes, List<String> violations) {
        if (mapping == null || !mapping.isParameter()) {
            return;
        }
        EventParameterType type = event.parameters().get(mapping.param());
        if (type == null) {
            violations.add("subscription '%s' maps parameter '%s', which event '%s' does not declare"
                    .formatted(subscription.id(), mapping.param(), subscription.event()));
        } else if (allowedTypes != null && !allowedTypes.contains(type)) {
            violations.add("subscription '%s' maps parameter '%s' of type %s to a time; it must be STRING or DATE"
                    .formatted(subscription.id(), mapping.param(), type));
        }
    }
}
