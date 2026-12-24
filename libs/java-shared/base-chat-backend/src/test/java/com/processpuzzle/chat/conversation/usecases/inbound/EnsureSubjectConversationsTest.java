package com.processpuzzle.chat.conversation.usecases.inbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.chat.conversation.domain.Conversation;
import com.processpuzzle.chat.conversation.domain.ConversationRepository;
import com.processpuzzle.chat.conversation.usecases.outbound.SubjectInfo;
import com.processpuzzle.chat.conversation.usecases.outbound.SubjectResolverPort;
import com.processpuzzle.chat.definition.domain.ChatDefinition;
import com.processpuzzle.chat.definition.domain.ChatDefinitionRepository;
import com.processpuzzle.chat.definition.domain.ChatLifecycle;
import com.processpuzzle.chat.definition.domain.Multiplicity;
import com.processpuzzle.chat.definition.domain.SubjectType;
import com.processpuzzle.core.definition.Channel;
import com.processpuzzle.core.security.CurrentPrincipal;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class EnsureSubjectConversationsTest {

    private static final String ORG = "sailrc";
    private static final String RACE = "04267aeb-28c0-42d0-a9d3-d00c62fd899e";

    private ConversationRepository conversations;
    private ChatDefinitionRepository definitions;
    private SubjectResolverPort subjects;
    private ConversationPlatformFacts facts;
    private EnsureSubjectConversations ensure;

    @BeforeEach
    void setUp() {
        conversations = mock(ConversationRepository.class);
        definitions = mock(ChatDefinitionRepository.class);
        subjects = mock(SubjectResolverPort.class);
        facts = mock(ConversationPlatformFacts.class);
        CurrentPrincipal principal = mock(CurrentPrincipal.class);
        when(principal.subject()).thenReturn(Optional.empty());
        @SuppressWarnings("unchecked")
        ObjectProvider<SubjectResolverPort> provider = mock(ObjectProvider.class);
        when(provider.getIfUnique(any())).thenReturn(subjects);
        ensure = new EnsureSubjectConversations(conversations, definitions, provider, mock(OrganizationGuard.class), principal, facts);
    }

    @Test
    void opensTheChannelOfAnExistingRaceOnce() {
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(ORG, Channel.RELEASED))
                .thenReturn(List.of(definition("sailrc-race-chat", ChatLifecycle.AUTO_CREATE, "sailrc-race")));
        when(subjects.resolve(ORG, SubjectType.ENTITY, "sailrc-race", RACE)).thenReturn(Optional.of(mock(SubjectInfo.class)));
        when(conversations.findByOrgKeyAndBindingKey(anyString(), anyString())).thenReturn(Optional.empty());

        List<Conversation> created = ensure.ensureFor(ORG, SubjectType.ENTITY, "sailrc-race", RACE);

        assertThat(created).singleElement().satisfies(conversation -> {
            assertThat(conversation.getDefinitionKey()).isEqualTo("sailrc-race-chat");
            assertThat(conversation.getSubjectId()).isEqualTo(RACE);
        });
        verify(conversations).saveAndFlush(any(Conversation.class));
        verify(facts).opened(any(Conversation.class));
    }

    @Test
    void titlesTheNewChannelWithTheSubjectLabel() {
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(ORG, Channel.RELEASED))
                .thenReturn(List.of(definition("sailrc-race-chat", ChatLifecycle.AUTO_CREATE, "sailrc-race")));
        when(subjects.resolve(ORG, SubjectType.ENTITY, "sailrc-race", RACE))
                .thenReturn(Optional.of(new SubjectInfo(null, null, "Spring Regatta · 2027-06-01")));
        when(conversations.findByOrgKeyAndBindingKey(anyString(), anyString())).thenReturn(Optional.empty());

        List<Conversation> created = ensure.ensureFor(ORG, SubjectType.ENTITY, "sailrc-race", RACE);

        assertThat(created).singleElement().satisfies(conversation -> assertThat(conversation.getTitle()).isEqualTo("Spring Regatta · 2027-06-01"));
    }

    @Test
    void fillsTheLabelIntoAChannelThatHasNone() {
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(ORG, Channel.RELEASED))
                .thenReturn(List.of(definition("sailrc-race-chat", ChatLifecycle.AUTO_CREATE, "sailrc-race")));
        when(subjects.resolve(ORG, SubjectType.ENTITY, "sailrc-race", RACE))
                .thenReturn(Optional.of(new SubjectInfo(null, null, "Spring Regatta · 2027-06-01")));
        Conversation existing = new Conversation();
        when(conversations.findByOrgKeyAndBindingKey(anyString(), anyString())).thenReturn(Optional.of(existing));

        assertThat(ensure.ensureFor(ORG, SubjectType.ENTITY, "sailrc-race", RACE)).isEmpty();
        assertThat(existing.getTitle()).isEqualTo("Spring Regatta · 2027-06-01");
    }

    @Test
    void leavesAChannelThatAlreadyExists() {
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(ORG, Channel.RELEASED))
                .thenReturn(List.of(definition("sailrc-race-chat", ChatLifecycle.AUTO_CREATE, "sailrc-race")));
        when(subjects.resolve(ORG, SubjectType.ENTITY, "sailrc-race", RACE)).thenReturn(Optional.of(mock(SubjectInfo.class)));
        when(conversations.findByOrgKeyAndBindingKey(anyString(), anyString())).thenReturn(Optional.of(new Conversation()));

        assertThat(ensure.ensureFor(ORG, SubjectType.ENTITY, "sailrc-race", RACE)).isEmpty();
        verify(conversations, never()).saveAndFlush(any(Conversation.class));
    }

    @Test
    void ignoresDefinitionsThatAreNotAutoCreateOrNotAboutTheSubjectType() {
        when(definitions.findByOrgKeyAndChannelOrderByDefinitionKeyAsc(ORG, Channel.RELEASED)).thenReturn(List.of(
                definition("on-demand", ChatLifecycle.ON_DEMAND, "sailrc-race"),
                definition("other-entity", ChatLifecycle.AUTO_CREATE, "boat")));

        assertThat(ensure.ensureFor(ORG, SubjectType.ENTITY, "sailrc-race", RACE)).isEmpty();
        verify(subjects, never()).resolve(anyString(), any(), anyString(), anyString());
    }

    private static ChatDefinition definition(String key, ChatLifecycle lifecycle, String subjectDefinition) {
        return ChatDefinition.builder()
                .orgKey(ORG)
                .definitionKey(key)
                .subjectType(SubjectType.ENTITY)
                .subjectDefinition(subjectDefinition)
                .multiplicity(Multiplicity.SINGLE)
                .lifecycle(lifecycle)
                .build();
    }
}
