package com.processpuzzle.event.adapter.inbound;

import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.event.domain.EventDefinition;
import com.processpuzzle.event.domain.EventDefinitionRepository;
import com.processpuzzle.event.domain.EventKind;
import com.processpuzzle.shared.event.DefinedEventOccurred;
import com.processpuzzle.shared.event.PlatformEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Recognises raw platform facts: every SYSTEM {@link EventDefinition} of the fact's organization whose
 * binding matches it is republished as a {@link DefinedEventOccurred}, carrying the definition's parameters
 * resolved against the fact — the implicit {@code subject} and the declared ones from its payload. That is all —
 * nothing is stored, and a fact no definition names is dropped.
 *
 * <p>{@code @TransactionalEventListener} with {@code REQUIRES_NEW}, the same shape as base-state's
 * {@code EntityObjectCreatedListener}: after commit, because a fact that rolled back never happened;
 * and in a transaction of its own, because the {@code DefinedEventOccurred} published here is itself
 * transactional — its subscribers fire when <em>this</em> transaction commits, and with the
 * publishing transaction already finished they would otherwise never fire at all.
 *
 * <p>An exception propagates on purpose: the event publication registry then keeps the publication
 * incomplete and redelivers it, which is the point of having one.
 */
@Component
class PlatformEventCatalogListener {

    private static final Logger LOG = LoggerFactory.getLogger(PlatformEventCatalogListener.class);

    private final EventDefinitionRepository repository;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectProvider<DataSpaceDirectory> dataSpaces;

    @Autowired
    PlatformEventCatalogListener(EventDefinitionRepository repository, ApplicationEventPublisher eventPublisher,
                                 ObjectProvider<DataSpaceDirectory> dataSpaces) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
        this.dataSpaces = dataSpaces;
    }

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void on(PlatformEvent fact) {
        // The running application's facts, so matched against the released catalog only: the organization's own
        // definitions first, then those of each common it is a member of. A starter's events live in its common.
        List<EventDefinition> candidates = new ArrayList<>(releasedCandidates(fact.orgKey(), fact));
        Set<String> ids = new HashSet<>();
        candidates.forEach(definition -> ids.add(definition.getId()));
        for (String common : commonsOf(fact.orgKey())) {
            for (EventDefinition definition : releasedCandidates(common, fact)) {
                if (ids.add(definition.getId())) {
                    candidates.add(definition);
                }
            }
        }
        for (EventDefinition definition : candidates) {
            if (definition.appliesTo(fact)) {
                LOG.debug("{} {} {}/{} is '{}'.", fact.orgKey(), fact.action(), fact.subjectType(), fact.subjectId(),
                        definition.getId());
                eventPublisher.publishEvent(new DefinedEventOccurred(fact.orgKey(), definition.getId(),
                        fact.subjectType(), fact.subjectId(), fact.payload(), fact.occurredAt(), definition.parametersOf(fact)));
            }
        }
    }

    /** The released definitions of {@code orgKey} that the fact's type and action name, each one owned by that org. */
    private List<EventDefinition> releasedCandidates(String orgKey, PlatformEvent fact) {
        return repository.findByOrgKeyAndChannelAndKindAndSubjectTypeAndAction(
                        orgKey, Channel.RELEASED, EventKind.SYSTEM, fact.subjectType(), fact.action()).stream()
                .filter(definition -> orgKey.equals(definition.getOrgKey()))
                .toList();
    }

    private Set<String> commonsOf(String orgKey) {
        DataSpaceDirectory directory = dataSpaces.getIfAvailable();
        return directory == null ? Set.of() : directory.commonsOf(orgKey);
    }
}
