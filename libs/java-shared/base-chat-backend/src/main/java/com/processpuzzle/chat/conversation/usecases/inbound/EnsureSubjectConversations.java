package com.processpuzzle.chat.conversation.usecases.inbound;

import com.processpuzzle.chat.conversation.domain.Conversation;
import com.processpuzzle.chat.conversation.domain.ConversationRepository;
import com.processpuzzle.chat.conversation.domain.ConversationStatus;
import com.processpuzzle.chat.conversation.usecases.outbound.PermitAllSubjectResolverPort;
import com.processpuzzle.chat.conversation.usecases.outbound.SubjectResolverPort;
import com.processpuzzle.chat.definition.domain.ChatDefinition;
import com.processpuzzle.chat.definition.domain.ChatDefinitionRepository;
import com.processpuzzle.chat.definition.domain.ChatLifecycle;
import com.processpuzzle.chat.definition.domain.SubjectType;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the conversations of the released {@code AUTO_CREATE} chat definitions that a subject lacks: a race
 * with an {@code AUTO_CREATE} chat gets its channel when it is created, and a subject that predates the chat gets
 * it the first time its conversations are read.
 *
 * <p>Only the creation happens here; who may read or post stays with {@link ResolveAccess}. A subject that does
 * not resolve gets nothing. The work runs in its own transaction, so it can be called after the subject's own
 * transaction has committed.
 */
@Service
@Transactional
public class EnsureSubjectConversations {

    private final ConversationRepository conversations;
    private final ChatDefinitionRepository definitions;
    private final SubjectResolverPort subjects;
    private final OrganizationGuard guard;
    private final CurrentPrincipal principal;
    private final ConversationPlatformFacts facts;

    public EnsureSubjectConversations(ConversationRepository conversations, ChatDefinitionRepository definitions,
                                      ObjectProvider<SubjectResolverPort> subjects, OrganizationGuard guard,
                                      CurrentPrincipal principal, ConversationPlatformFacts facts) {
        this.conversations = conversations;
        this.definitions = definitions;
        this.subjects = subjects.getIfUnique(PermitAllSubjectResolverPort::new);
        this.guard = guard;
        this.principal = principal;
        this.facts = facts;
    }

    /**
     * @param subjectDefinition narrows to one subject definition; null for any
     * @return the conversations created by this call; empty when every {@code AUTO_CREATE} definition of the
     *         subject already has its conversation, or none applies
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<Conversation> ensureFor(String orgKey, SubjectType subjectType, String subjectDefinition, String subjectId) {
        guard.requireAccess(orgKey);
        if (subjectId == null || subjectId.isBlank()) {
            return List.of();
        }
        List<Conversation> created = new ArrayList<>();
        for (ChatDefinition definition : definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(orgKey, Channel.RELEASED)) {
            if (definition.getLifecycle() != ChatLifecycle.AUTO_CREATE || definition.getSubjectType() != subjectType) {
                continue;
            }
            if (subjectDefinition != null && !subjectDefinition.equals(definition.getSubjectDefinition())) {
                continue;
            }
            subjects.resolve(orgKey, subjectType, definition.getSubjectDefinition(), subjectId)
                    .ifPresent(subject -> ensureOne(orgKey, definition, subjectId, subject.label(), created));
        }
        return created;
    }

    private void ensureOne(String orgKey, ChatDefinition definition, String subjectId, String label, List<Conversation> created) {
        String bindingKey = Conversation.bindingKeyOf(definition.getDefinitionKey(), subjectId);
        Optional<Conversation> existing = conversations.findByOrgKeyAndBindingKey(orgKey, bindingKey);
        if (existing.isPresent()) {
            Conversation conversation = existing.get();
            if (conversation.getTitle() == null && label != null && !label.isBlank()) {
                conversation.setTitle(label);
            }
            return;
        }
        Conversation conversation = Conversation.builder()
                .orgKey(orgKey)
                .definitionKey(definition.getDefinitionKey())
                .subjectType(definition.getSubjectType())
                .subjectDefinition(definition.getSubjectDefinition())
                .subjectId(subjectId)
                .title(label == null || label.isBlank() ? null : label)
                .status(ConversationStatus.OPEN)
                .bindingKey(bindingKey)
                .createdBy(principal.subject().orElse("system"))
                .createdByName(principal.displayName().orElse(null))
                .createdAt(Instant.now())
                .build();
        try {
            conversations.saveAndFlush(conversation);
        } catch (DataIntegrityViolationException e) {
            // A concurrent call created it first.
            return;
        }
        facts.opened(conversation);
        created.add(conversation);
    }
}
