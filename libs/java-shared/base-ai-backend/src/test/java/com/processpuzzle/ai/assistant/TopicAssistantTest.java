package com.processpuzzle.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.assist.AssistantTopic;
import com.processpuzzle.core.assist.TopicAccessDeniedException;
import com.processpuzzle.core.assist.TopicContext;
import com.processpuzzle.core.assist.TopicTools;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import reactor.core.publisher.Flux;

class TopicAssistantTest {

    private static final UUID SESSION = UUID.randomUUID();

    @Test
    void aMessageGoesToTheModelWithTheSystemPromptAndItsReplyIsReturned() {
        ChatModel model = modelReplying("Saved the invoice draft.");
        TopicAssistant assistant = assistant(model, sessionsWithHistory(List.of()), new RecordingAudit(),
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));

        String reply = assistant.respond(SESSION, "Define an invoice entity.");

        assertThat(reply).isEqualTo("Saved the invoice draft.");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(prompt.getValue().getContents())
            .contains(DesignTopic.SYSTEM_PROMPT)
            .contains("Define an invoice entity.");
    }

    @Test
    void theReplyIsHandedOnPieceByPieceAsTheModelProducesIt() {
        ChatModel model = modelReplying("Saved ", "the invoice ", "draft.");
        TopicAssistant assistant = assistant(model, sessionsWithHistory(List.of()), new RecordingAudit(),
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));
        List<String> deltas = new ArrayList<>();

        String reply = assistant.respond(SESSION, "Define an invoice entity.", deltas::add);

        assertThat(deltas).containsExactly("Saved ", "the invoice ", "draft.");
        assertThat(reply).isEqualTo("Saved the invoice draft.");
    }

    @Test
    void theEarlierMessagesOfTheSessionReachTheModelBeforeTheNewOne() {
        ChatModel model = modelReplying("Renamed it.");
        TopicAssistant assistant = assistant(model,
            sessionsWithHistory(List.of(new UserMessage("Define an invoice entity."),
                new AssistantMessage("Saved the invoice draft."))),
            new RecordingAudit(), new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));

        assistant.respond(SESSION, "Rename it to bill.");

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(prompt.getValue().getContents())
            .contains("Define an invoice entity.", "Saved the invoice draft.", "Rename it to bill.");
    }

    @Test
    void theWholeReplyIsKeptInTheSession() {
        AssistantSessions sessions = sessionsWithHistory(List.of());
        TopicAssistant assistant = assistant(modelReplying("Saved", "."), sessions, new RecordingAudit(),
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));

        assistant.respond(SESSION, "Define an invoice entity.");

        verify(sessions).append(eq(SESSION), eq("acme"), eq("ada-subject"), eq("Define an invoice entity."), eq("Saved."));
    }

    @Test
    void aFinishedTurnIsAuditedWithItsCallerAndWhatTheLastChunkSaysAboutTheModel() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(
            chunk("Done."),
            ChatResponse.builder()
                .generations(List.of(new Generation(new AssistantMessage(""))))
                .metadata(ChatResponseMetadata.builder().model("mistral-large-latest").usage(new DefaultUsage(73, 12)).build())
                .build()));
        RecordingAudit audit = new RecordingAudit();
        TopicAssistant assistant = assistant(model, sessionsWithHistory(List.of()), audit,
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));

        assistant.respond(SESSION, "Define an invoice entity.");

        assertThat(audit.turns).singleElement().satisfies(turn -> {
            assertThat(turn.principal()).isEqualTo("Ada");
            assertThat(turn.organization()).isEqualTo("acme");
            assertThat(turn.model()).isEqualTo("mistral-large-latest");
            assertThat(turn.promptTokens()).isEqualTo(73);
            assertThat(turn.completionTokens()).isEqualTo(12);
            assertThat(turn.toolCalls()).isZero();
        });
    }

    @Test
    void aTurnOverTheDailyLimitNeverReachesTheModel() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        AssistantQuota exhausted = new AssistantQuota() {
            @Override
            public void checkTurnAllowed(String organization) {
                throw new AssistantQuotaExceededException(organization);
            }

            @Override
            public void recordTurn(String organization, long tokens) {
                // Nothing is recorded for a refused turn.
            }
        };
        TopicAssistant assistant = assistant(model, sessionsWithHistory(List.of()), new RecordingAudit(), exhausted);

        assertThatThrownBy(() -> assistant.respond(SESSION, "Define an invoice entity."))
            .isInstanceOf(AssistantQuotaExceededException.class);
        verify(model, never()).stream(any(Prompt.class));
    }

    @Test
    void theTopicOfTheConversationSelectsThePromptAndIsAudited() {
        ChatModel model = modelReplying("Your start cost you 9 s.");
        RecordingAudit audit = new RecordingAudit();
        AssistantSessions sessions = sessionsWithHistory(List.of());
        TopicAssistant assistant = assistantWith(model, sessions, audit, new StubTopic("race-advice", "You debrief races.", false));

        String reply = assistant.respond(SESSION, "race-advice", "race-42", "Where did I lose time?", delta -> { });

        assertThat(reply).isEqualTo("Your start cost you 9 s.");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(prompt.getValue().getContents()).contains("You debrief races.").doesNotContain(DesignTopic.SYSTEM_PROMPT);
        verify(sessions).history(SESSION, "acme", "ada-subject", "race-advice", "race-42");
        assertThat(audit.turns).singleElement().satisfies(turn -> assertThat(turn.topic()).isEqualTo("race-advice"));
    }

    @Test
    void theTopicIsToldWhoIsAskingAndWhatTheConversationIsAbout() {
        StubTopic topic = new StubTopic("race-advice", "You debrief races.", false);
        TopicAssistant assistant = assistantWith(modelReplying("Ok."), sessionsWithHistory(List.of()), new RecordingAudit(), topic);

        assistant.respond(SESSION, "race-advice", "race-42", "Hi", delta -> { });

        assertThat(topic.context).isEqualTo(new TopicContext("acme", "ada-subject", "Ada", "race-42"));
        assertThat(topic.checkedTarget).isEqualTo("race-42");
    }

    @Test
    void aCallerTheTopicRefusesNeverReachesTheModelOrTheSession() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        AssistantSessions sessions = sessionsWithHistory(List.of());
        TopicAssistant assistant = assistantWith(model, sessions, new RecordingAudit(), new StubTopic("race-advice", "p", true));

        assertThatThrownBy(() -> assistant.respond(SESSION, "race-advice", "race-42", "Hi", delta -> { }))
            .isInstanceOf(TopicAccessDeniedException.class);
        assertThatThrownBy(() -> assistant.openSession("race-advice", "race-42"))
            .isInstanceOf(TopicAccessDeniedException.class);
        verify(model, never()).stream(any(Prompt.class));
        verify(sessions, never()).open(anyString(), anyString(), anyString(), any());
    }

    @Test
    void anUnknownTopicIsRefusedBeforeAnyModelCall() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        TopicAssistant assistant = assistant(model, sessionsWithHistory(List.of()), new RecordingAudit(),
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000));

        assertThatThrownBy(() -> assistant.respond(SESSION, "nope", null, "Hi", delta -> { }))
            .isInstanceOf(UnknownAssistantTopicException.class);
        assertThatThrownBy(() -> assistant.openSession("nope", null)).isInstanceOf(UnknownAssistantTopicException.class);
        verify(model, never()).stream(any(Prompt.class));
    }

    @Test
    void aNewConversationIsStoredWithItsTopicAndTarget() {
        AssistantSessions sessions = sessionsWithHistory(List.of());
        TopicAssistant assistant = assistantWith(modelReplying("Ok."), sessions, new RecordingAudit(),
            new StubTopic("race-advice", "p", false), new StubTopic("design", "d", false));

        assistant.openSession("race-advice", " race-42 ");
        assistant.openSession();

        verify(sessions).open("acme", "ada-subject", "race-advice", "race-42");
        verify(sessions).open("acme", "ada-subject", "design", null);
    }

    @Test
    void twoTopicsWithTheSameNameAreAConfigurationError() {
        StubTopic first = new StubTopic("race-advice", "p", false);
        assertThatThrownBy(() -> new TopicAssistant(organization -> null, new FixedAccess(), new RecordingAudit(),
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000), sessionsWithHistory(List.of()),
            List.of(first, new StubTopic("race-advice", "q", false))))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("race-advice");
    }

    private static TopicAssistant assistantWith(ChatModel model, AssistantSessions sessions, AssistantAuditLog audit,
                                                AssistantTopic... topics) {
        return new TopicAssistant(organization -> ChatClient.create(model), new FixedAccess(), audit,
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000), sessions, List.of(topics));
    }

    /** A topic that records what it was asked, and refuses every caller when told to. */
    private static final class StubTopic implements AssistantTopic {

        private final String id;
        private final String prompt;
        private final boolean refuses;
        private TopicContext context;
        private String checkedTarget;

        StubTopic(String id, String prompt, boolean refuses) {
            this.id = id;
            this.prompt = prompt;
            this.refuses = refuses;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public String systemPrompt() {
            return prompt;
        }

        @Override
        public void checkAccess(String organization, String target) {
            checkedTarget = target;
            if (refuses) {
                throw new TopicAccessDeniedException("refused");
            }
        }

        @Override
        public TopicTools tools(TopicContext requested) {
            context = requested;
            return TopicTools.none();
        }
    }

    /** A model that answers in the given pieces, one chunk each, the way a streamed reply arrives. */
    private static ChatModel modelReplying(String... pieces) {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        when(model.stream(any(Prompt.class))).thenReturn(Flux.fromIterable(Arrays.stream(pieces).map(TopicAssistantTest::chunk).toList()));
        return model;
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    /** Sessions whose history is the given messages; the exchanges are recorded on the mock for the tests to check. */
    private static AssistantSessions sessionsWithHistory(List<Message> history) {
        AssistantSessions sessions = mock(AssistantSessions.class);
        when(sessions.history(any(UUID.class), anyString(), anyString(), anyString(), any())).thenReturn(history);
        return sessions;
    }

    private static TopicAssistant assistant(ChatModel model, AssistantSessions sessions, AssistantAuditLog audit,
                                             AssistantQuota quota) {
        FixedAccess access = new FixedAccess();
        DesignTopic design = new DesignTopic(new DefinitionDrafts(List.of(new InMemoryAuthoringParticipant("entity"))),
            access, new AssistantLimits(5, 3), audit);
        return new TopicAssistant(organization -> ChatClient.create(model), access, audit, quota, sessions, List.of(design));
    }

    private static final class RecordingAudit implements AssistantAuditLog {

        private final List<Turn> turns = new ArrayList<>();

        @Override
        public void assist(Assist assist) {
            // Assists are not what this test checks.
        }

        @Override
        public void toolCall(ToolCall call) {
            // Tool calls are not what this test checks.
        }

        @Override
        public void turn(Turn turn) {
            turns.add(turn);
        }
    }

    private record FixedAccess() implements AssistantAccess {

        @Override
        public String currentOrganization() {
            return "acme";
        }

        @Override
        public boolean mayDesign() {
            return true;
        }

        @Override
        public String principal() {
            return "Ada";
        }

        @Override
        public String subject() {
            return "ada-subject";
        }
    }
}
