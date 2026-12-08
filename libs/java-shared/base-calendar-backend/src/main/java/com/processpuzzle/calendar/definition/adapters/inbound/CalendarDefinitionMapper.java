package com.processpuzzle.calendar.definition.adapters.inbound;

import com.processpuzzle.calendar.definition.domain.CalendarDefinition;
import com.processpuzzle.calendar.definition.domain.CalendarKind;
import com.processpuzzle.calendar.definition.domain.CalendarVisibility;
import com.processpuzzle.calendar.definition.domain.EntryKind;
import com.processpuzzle.calendar.definition.domain.EventSubscription;
import com.processpuzzle.calendar.definition.domain.PublicDetail;
import com.processpuzzle.calendar.model.CalendarDefinitionInput;
import com.processpuzzle.calendar.model.CalendarEventAction;
import com.processpuzzle.calendar.model.CalendarEventEntryKind;
import com.processpuzzle.calendar.model.CalendarEventEntryTemplate;
import com.processpuzzle.calendar.model.CalendarEventFieldMapping;
import com.processpuzzle.calendar.model.CalendarEventSubscription;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Between the generated {@code com.processpuzzle.calendar.model} DTOs and the domain. The enums are separate
 * vocabularies on each side and are translated by name. A field the input leaves out takes the domain's
 * cautious default, never an open one.
 */
@Component
public class CalendarDefinitionMapper {

    public CalendarDefinition toDomain(CalendarDefinitionInput input) {
        return CalendarDefinition.builder()
                .name(input.getName())
                .description(input.getDescription())
                .kind(input.getKind() == null ? CalendarKind.TEAM : CalendarKind.valueOf(input.getKind().name()))
                .visibility(input.getVisibility() == null
                        ? CalendarVisibility.AUTHENTICATED : CalendarVisibility.valueOf(input.getVisibility().name()))
                .readRoles(copy(input.getReadRoles()))
                .bookRoles(copy(input.getBookRoles()))
                .manageRoles(copy(input.getManageRoles()))
                .publicDetail(input.getPublicDetail() == null
                        ? PublicDetail.BUSY_ONLY : PublicDetail.valueOf(input.getPublicDetail().name()))
                .allowedKinds(kinds(input.getAllowedKinds()))
                .capacity(input.getCapacity() == null ? 1 : input.getCapacity())
                .slotMinutes(input.getSlotMinutes())
                .minDurationMinutes(input.getMinDurationMinutes())
                .maxDurationMinutes(input.getMaxDurationMinutes())
                .horizonDays(input.getHorizonDays())
                .eventSubscriptions(subscriptions(input.getEventSubscriptions()))
                .version(input.getVersion())
                .build();
    }

    public com.processpuzzle.calendar.model.CalendarDefinition toModel(CalendarDefinition definition) {
        return new com.processpuzzle.calendar.model.CalendarDefinition()
                .key(definition.getDefinitionKey())
                .name(definition.getName())
                .description(definition.getDescription())
                .kind(com.processpuzzle.calendar.model.CalendarKind.valueOf(definition.getKind().name()))
                .visibility(com.processpuzzle.calendar.model.CalendarVisibility.valueOf(definition.getVisibility().name()))
                .readRoles(new ArrayList<>(definition.getReadRoles()))
                .bookRoles(new ArrayList<>(definition.getBookRoles()))
                .manageRoles(new ArrayList<>(definition.getManageRoles()))
                .publicDetail(com.processpuzzle.calendar.model.PublicDetail.valueOf(definition.getPublicDetail().name()))
                .allowedKinds(definition.effectiveKinds().stream()
                        .map(kind -> com.processpuzzle.calendar.model.EntryKind.valueOf(kind.name())).toList())
                .capacity(definition.getCapacity())
                .slotMinutes(definition.getSlotMinutes())
                .minDurationMinutes(definition.getMinDurationMinutes())
                .maxDurationMinutes(definition.getMaxDurationMinutes())
                .horizonDays(definition.getHorizonDays())
                .eventSubscriptions(modelSubscriptions(definition.getEventSubscriptions()))
                .version(definition.getVersion())
                .createdAt(offset(definition.getCreatedAt()))
                .updatedAt(offset(definition.getUpdatedAt()));
    }

    private static List<String> copy(List<String> values) {
        return values == null ? new ArrayList<>() : new ArrayList<>(values);
    }

    private static List<EntryKind> kinds(List<com.processpuzzle.calendar.model.EntryKind> values) {
        return values == null
                ? new ArrayList<>()
                : new ArrayList<>(values.stream().map(kind -> kind == null ? null : EntryKind.valueOf(kind.name())).toList());
    }

    private static List<EventSubscription> subscriptions(List<CalendarEventSubscription> values) {
        if (values == null) {
            return new ArrayList<>();
        }
        List<EventSubscription> domain = new ArrayList<>();
        for (CalendarEventSubscription value : values) {
            domain.add(value == null ? null : subscription(value));
        }
        return domain;
    }

    private static EventSubscription subscription(CalendarEventSubscription value) {
        return new EventSubscription(value.getId(), value.getEvent(), domainAction(value.getAction()),
                template(value.getEntry()), value.getTarget());
    }

    private static EventSubscription.Action domainAction(CalendarEventAction action) {
        return action == null ? null : EventSubscription.Action.valueOf(action.name());
    }

    private static EventSubscription.EntryTemplate template(CalendarEventEntryTemplate value) {
        if (value == null) {
            return null;
        }
        return new EventSubscription.EntryTemplate(domainKind(value.getKind()),
                mapping(value.getTitle()), mapping(value.getStart()), mapping(value.getEnd()),
                mapping(value.getCategory()), mapping(value.getLocation()), Boolean.TRUE.equals(value.getReference()));
    }

    private static EventSubscription.EntryKindName domainKind(CalendarEventEntryKind kind) {
        return kind == null ? null : EventSubscription.EntryKindName.valueOf(kind.name());
    }

    private static EventSubscription.Mapping mapping(CalendarEventFieldMapping value) {
        return value == null ? null : new EventSubscription.Mapping(value.getParam(), value.getLiteral());
    }

    private static List<CalendarEventSubscription> modelSubscriptions(List<EventSubscription> values) {
        List<CalendarEventSubscription> model = new ArrayList<>();
        for (EventSubscription value : values) {
            model.add(value == null ? null : modelSubscription(value));
        }
        return model;
    }

    private static CalendarEventSubscription modelSubscription(EventSubscription value) {
        return new CalendarEventSubscription()
                .id(value.id())
                .event(value.event())
                .action(modelAction(value.action()))
                .entry(modelTemplate(value.entry()))
                .target(value.target());
    }

    private static CalendarEventAction modelAction(EventSubscription.Action action) {
        return action == null ? null : CalendarEventAction.valueOf(action.name());
    }

    private static CalendarEventEntryKind modelKind(EventSubscription.EntryKindName kind) {
        return kind == null ? null : CalendarEventEntryKind.valueOf(kind.name());
    }

    private static CalendarEventEntryTemplate modelTemplate(EventSubscription.EntryTemplate value) {
        if (value == null) {
            return null;
        }
        return new CalendarEventEntryTemplate()
                .kind(modelKind(value.kind()))
                .title(modelMapping(value.title()))
                .start(modelMapping(value.start()))
                .end(modelMapping(value.end()))
                .category(modelMapping(value.category()))
                .location(modelMapping(value.location()))
                .reference(value.reference());
    }

    private static CalendarEventFieldMapping modelMapping(EventSubscription.Mapping value) {
        return value == null ? null : new CalendarEventFieldMapping().param(value.param()).literal(value.literal());
    }

    private static OffsetDateTime offset(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
