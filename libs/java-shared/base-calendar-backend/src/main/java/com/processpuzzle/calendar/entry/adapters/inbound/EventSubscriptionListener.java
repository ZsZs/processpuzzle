package com.processpuzzle.calendar.entry.adapters.inbound;

import com.processpuzzle.calendar.entry.usecases.inbound.ApplyEventSubscriptions;
import com.processpuzzle.shared.event.DefinedEventOccurred;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hands every catalogued event occurrence to the calendars that subscribe to it. Listens only to
 * {@link DefinedEventOccurred} from api-contracts, so the calendar needs no dependency on base-event or base-state.
 *
 * <p>{@code REQUIRES_NEW} and after commit, for the reasons {@code PlatformEvent} gives.
 */
@Component
class EventSubscriptionListener {

    private final ApplyEventSubscriptions apply;

    EventSubscriptionListener(ApplyEventSubscriptions apply) {
        this.apply = apply;
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(DefinedEventOccurred occurred) {
        apply.apply(occurred);
    }
}
