package com.processpuzzle.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.processpuzzle.core.assist.TopicAccessDeniedException;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AssistantEndpointTest {

    private static final String TURN = "/organizations/acme/assistant/turns";
    private static final UUID SESSION = UUID.randomUUID();

    private TopicAssistant assistant;
    private AssistantAccess access;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        assistant = mock(TopicAssistant.class);
        access = mock(AssistantAccess.class);
        when(access.currentOrganization()).thenReturn("acme");
                when(assistant.openSession(any(), any())).thenReturn(SESSION);
        mvc = MockMvcBuilders.standaloneSetup(new AssistantEndpoint(assistant, access)).build();
    }

    @Test
    void aTurnStreamsTheReplyThenDone() throws Exception {
        when(assistant.respond(any(UUID.class), any(), any(), eq("Define invoice."), any())).thenAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(4);
            onDelta.accept("Saved ");
            onDelta.accept("the draft.");
            return "Saved the draft.";
        });

        MvcResult result = mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Define invoice.\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
        String body = mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("event:session", "data:" + SESSION, "event:delta", "data:Saved ", "data:the draft.",
            "event:reply", "data:Saved the draft.", "event:done");
        assertThat(body.indexOf("event:delta")).isLessThan(body.indexOf("event:reply"));
    }

    @Test
    void aTurnInAnExistingSessionContinuesItRatherThanOpeningAnother() throws Exception {
        UUID existing = UUID.randomUUID();
        when(assistant.respond(eq(existing), any(), any(), anyString(), any())).thenReturn("Renamed.");

        MvcResult result = mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Rename it.\",\"sessionId\":\"" + existing + "\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
        String body = mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("data:" + existing);
        verify(assistant, never()).openSession(any(), any());
    }

    @Test
    void aNewSessionIsOpenedForTheTopicAndTargetTheRequestNames() throws Exception {
        when(assistant.openSession("race-advice", "race-42")).thenReturn(SESSION);
        when(assistant.respond(eq(SESSION), eq("race-advice"), eq("race-42"), anyString(), any())).thenReturn("Done.");

        MvcResult result = mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Where did I lose time?\",\"topic\":\"race-advice\",\"target\":\"race-42\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
        String body = mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("data:" + SESSION, "data:Done.");
    }

    @Test
    void aTurnOfATopicNobodyOffersIsNotFound() throws Exception {
        when(assistant.openSession(eq("nope"), any())).thenThrow(new UnknownAssistantTopicException("nope", Set.of("design")));

        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hello.\",\"topic\":\"nope\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void aTooLongTopicOrTargetIsRejected() throws Exception {
        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hello.\",\"topic\":\"" + "t".repeat(AssistantEndpoint.MAX_TOPIC_LENGTH + 1) + "\"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hello.\",\"target\":\"" + "t".repeat(AssistantEndpoint.MAX_TARGET_LENGTH + 1) + "\"}"))
            .andExpect(status().isBadRequest());
        verify(assistant, never()).openSession(any(), any());
    }

    @Test
    void aTurnInASessionThatIsNotTheCallersIsNotFound() throws Exception {
        UUID theirs = UUID.randomUUID();
        when(assistant.respond(eq(theirs), any(), any(), anyString(), any())).thenThrow(new AssistantSessionNotFoundException(theirs));

        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Rename it.\",\"sessionId\":\"" + theirs + "\"}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void aCallerTheTopicRefusesIsForbiddenBeforeAnyModelCall() throws Exception {
        when(assistant.openSession(any(), any())).thenThrow(new TopicAccessDeniedException("no"));

        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Define invoice.\"}"))
            .andExpect(status().isForbidden());
        verify(assistant, never()).respond(any(UUID.class), any(), any(), anyString(), any());
    }

    @Test
    void aTurnForAnotherOrganizationIsForbidden() throws Exception {
        mvc.perform(post("/organizations/globex/assistant/turns").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Define invoice.\"}"))
            .andExpect(status().isForbidden());
        verify(assistant, never()).respond(any(UUID.class), any(), any(), anyString(), any());
    }

    @Test
    void anEmptyOrOversizedMessageIsRejected() throws Exception {
        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\" \"}"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"" + "x".repeat(AssistantEndpoint.MAX_MESSAGE_LENGTH + 1) + "\"}"))
            .andExpect(status().isBadRequest());
        verify(assistant, never()).respond(any(UUID.class), any(), any(), anyString(), any());
    }

    @Test
    void aTurnOfAnOrganizationWithoutAnAiSubscriptionIsPreconditionRequired() throws Exception {
        when(assistant.respond(any(UUID.class), any(), any(), anyString(), any())).thenThrow(new AssistantNotConfiguredException("acme"));

        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Define invoice.\"}"))
            .andExpect(status().isPreconditionRequired());
    }

    @Test
    void aTurnOverTheOrganizationsDailyLimitIsTooManyRequests() throws Exception {
        when(assistant.respond(any(UUID.class), any(), any(), anyString(), any())).thenThrow(new AssistantQuotaExceededException("acme"));

        mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Define invoice.\"}"))
            .andExpect(status().isTooManyRequests());
    }

    @Test
    void aFailingModelCallBecomesAnErrorEventNotABrokenStream() throws Exception {
        when(assistant.respond(any(UUID.class), any(), any(), anyString(), any())).thenThrow(new IllegalStateException("gateway down"));

        MvcResult result = mvc.perform(post(TURN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Define invoice.\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
        String body = mvc.perform(asyncDispatch(result)).andReturn().getResponse().getContentAsString();

        assertThat(body).contains("event:error").doesNotContain("gateway down");
    }
}
