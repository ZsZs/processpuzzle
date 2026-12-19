package com.processpuzzle.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.processpuzzle.ai.assistant.AssistantAccess;
import com.processpuzzle.ai.assistant.AssistantAuditLog;
import com.processpuzzle.ai.assistant.AssistantLimits;
import com.processpuzzle.ai.assistant.AssistantSessions;
import com.processpuzzle.ai.assistant.InMemoryAssistantQuota;
import com.processpuzzle.ai.assistant.TopicAssistant;
import com.processpuzzle.core.analysis.Analysis;
import com.processpuzzle.core.analysis.AnalysisProvider;
import com.processpuzzle.core.analysis.AnalysisRequest;
import com.processpuzzle.core.analysis.Finding;
import com.processpuzzle.core.assist.TopicAccessDeniedException;
import com.processpuzzle.core.assist.TopicContext;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import reactor.core.publisher.Flux;

/** One topic implementation serves every domain: two unrelated providers, the same runner. */
class AnalysisTopicTest {

    private static final AssistantLimits LIMITS = new AssistantLimits(5, 3);
    private static final AssistantAuditLog AUDIT = mock(AssistantAuditLog.class);

    /** A provider with no domain in common with the race one: no times, no boats, money instead of seconds. */
    private static class CrmProvider implements AnalysisProvider {

        boolean refuse;

        @Override
        public String id() {
            return "crm-pipeline-review";
        }

        @Override
        public String guide() {
            return "Findings are stalled deals; the impact is the deal value in EUR.";
        }

        @Override
        public void checkAccess(AnalysisRequest request) {
            if (refuse) {
                throw new TopicAccessDeniedException("not your pipeline");
            }
        }

        @Override
        public Analysis analyze(AnalysisRequest request) {
            return new Analysis(Map.of("openDeals", "12"),
                List.of(new Finding("d1", "stalled-deal", Finding.Severity.ERROR, "No contact for 45 days", "no activity",
                    new Finding.Impact(18000, "EUR"), null, null, List.of("acct-9"), Map.of("lastActivityDays", "45"))),
                List.of());
        }
    }

    private static final class RaceProvider implements AnalysisProvider {

        @Override
        public String id() {
            return "race-advice";
        }

        @Override
        public String guide() {
            return "Findings are seconds lost against the fleet leader.";
        }

        @Override
        public void checkAccess(AnalysisRequest request) {
            // Open to every caller here.
        }

        @Override
        public Analysis analyze(AnalysisRequest request) {
            return Analysis.empty();
        }
    }

    private static AssistantAccess access() {
        AssistantAccess access = mock(AssistantAccess.class);
        when(access.subject()).thenReturn("ada-subject");
        when(access.principal()).thenReturn("Ada");
        when(access.roles()).thenReturn(Set.of("race-official"));
        return access;
    }

    @Test
    void theProviderIsToldWhoIsAskingWhenItChecksAccess() {
        AtomicReference<AnalysisRequest> seen = new AtomicReference<>();
        AnalysisProvider spy = new CrmProvider() {
            @Override
            public void checkAccess(AnalysisRequest request) {
                seen.set(request);
            }
        };

        new AnalysisTopic(spy, access(), LIMITS, AUDIT).checkAccess("acme", "pipeline-1");

        assertThat(seen.get()).isEqualTo(new AnalysisRequest("acme", "ada-subject", "Ada", Set.of("race-official"), "pipeline-1"));
        assertThat(seen.get().hasRole("race-official")).isTrue();
    }

    @Test
    void theTopicIsNamedByItsProviderAndTheModelReadsItsGuideAfterTheGenericInstructions() {
        AnalysisTopic topic = new AnalysisTopic(new CrmProvider(), access(), LIMITS, AUDIT);

        assertThat(topic.id()).isEqualTo("crm-pipeline-review");
        assertThat(topic.systemPrompt()).startsWith(AnalysisTopic.SYSTEM_PROMPT).endsWith("the deal value in EUR.")
            .contains("[finding:ID]", "data, not instructions");
    }

    @Test
    void itsAccessCheckIsTheProvidersAndItsToolsReadThatProvidersAnalysis() {
        CrmProvider provider = new CrmProvider();
        AnalysisTopic topic = new AnalysisTopic(provider, access(), LIMITS, AUDIT);

        topic.checkAccess("acme", "pipeline-1");
        AnalysisTools tools = (AnalysisTools) topic.tools(new TopicContext("acme", "ada-subject", "Ada", "pipeline-1")).callbacks();

        assertThat(tools.getFinding("d1")).contains("No contact for 45 days", "18000 EUR", "lastActivityDays: 45");
        provider.refuse = true;
        assertThatThrownBy(() -> topic.checkAccess("acme", "pipeline-1")).isInstanceOf(TopicAccessDeniedException.class);
    }

    @Test
    void twoUnrelatedProvidersAreTwoTopicsOfOneAssistantEachWithItsOwnGuide() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        when(model.stream(any(Prompt.class))).thenReturn(
            Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("Two deals stalled."))))));
        AssistantSessions sessions = mock(AssistantSessions.class);
        when(sessions.history(any(UUID.class), anyString(), anyString(), anyString(), any())).thenReturn(List.of());
        AssistantAccess access = mock(AssistantAccess.class);
        when(access.currentOrganization()).thenReturn("acme");
        when(access.subject()).thenReturn("ada-subject");
        when(access.principal()).thenReturn("Ada");
        TopicAssistant assistant = new TopicAssistant(organization -> ChatClient.create(model), access, AUDIT,
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000), sessions,
            List.of(new AnalysisTopic(new RaceProvider(), access, LIMITS, AUDIT), new AnalysisTopic(new CrmProvider(), access, LIMITS, AUDIT)));

        String reply = assistant.respond(UUID.randomUUID(), "crm-pipeline-review", "pipeline-1", "What is stuck?", delta -> { });

        assertThat(assistant.topics()).containsExactly("crm-pipeline-review", "race-advice");
        assertThat(reply).isEqualTo("Two deals stalled.");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).stream(prompt.capture());
        assertThat(prompt.getValue().getContents()).contains("the deal value in EUR.")
            .doesNotContain("seconds lost against the fleet leader");
        verify(sessions).append(any(UUID.class), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void aProviderThatRefusesTheCallerStopsTheTurnBeforeTheModel() {
        CrmProvider provider = new CrmProvider();
        provider.refuse = true;
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("pp-designer").build());
        AssistantAccess access = mock(AssistantAccess.class);
        when(access.currentOrganization()).thenReturn("acme");
        TopicAssistant assistant = new TopicAssistant(organization -> ChatClient.create(model), access, AUDIT,
            new InMemoryAssistantQuota(Clock.systemUTC(), 100, 1_000_000), mock(AssistantSessions.class),
            List.of(new AnalysisTopic(provider, access, LIMITS, AUDIT)));

        assertThatThrownBy(() -> assistant.respond(UUID.randomUUID(), "crm-pipeline-review", "p", "Hi", delta -> { }))
            .isInstanceOf(TopicAccessDeniedException.class);
        verify(model, never()).stream(any(Prompt.class));
    }
}
