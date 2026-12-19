package com.processpuzzle.ai.assistant;

import com.processpuzzle.core.assist.AssistantTopic;
import com.processpuzzle.core.assist.TopicContext;
import com.processpuzzle.core.assist.TopicTools;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * Answers one message of a conversation with the model, letting it call the tools of the conversation's topic. The
 * model is the one the caller's organization has subscribed to, with its own key; an organization without a
 * subscription has no assistant. Each finished turn is audited with the topic, the model that answered and the tokens
 * it used.
 *
 * <p>A conversation belongs to one topic and its target, fixed when it is opened: the model reads the conversation's
 * recent messages first, and the exchange is kept in it afterwards. The answer is streamed: each piece of text is
 * handed on as the model produces it, and the whole of it is what the conversation keeps. The topic's tools are built
 * fresh for each turn, with the caller read once at its start, so the caps start again and no tool depends on the
 * thread it runs on. The topic checks the caller's access before any model call, on every turn.
 */
public class TopicAssistant {

    private final AssistantModels models;
    private final AssistantAccess access;
    private final AssistantAuditLog audit;
    private final AssistantQuota quota;
    private final AssistantSessions sessions;
    private final Map<String, AssistantTopic> topics;

    public TopicAssistant(AssistantModels models, AssistantAccess access, AssistantAuditLog audit,
                          AssistantQuota quota, AssistantSessions sessions, List<AssistantTopic> topics) {
        this.models = models;
        this.access = access;
        this.audit = audit;
        this.quota = quota;
        this.sessions = sessions;
        this.topics = topics.stream().collect(Collectors.toMap(AssistantTopic::id, Function.identity(), (first, second) -> {
            throw new IllegalStateException("Two assistant topics are named '%s'".formatted(first.id()));
        }, TreeMap::new));
    }

    /** The names of the topics, in name order. */
    public Set<String> topics() {
        return topics.keySet();
    }

    /**
     * Opens a new conversation for the caller in their organization.
     *
     * @param topic  the topic's name; {@code null} means {@link DesignTopic#ID}
     * @param target what the conversation is about, as the topic reads it; {@code null} or blank for none
     * @throws UnknownAssistantTopicException before anything is stored, when no topic has the name
     * @throws com.processpuzzle.core.assist.TopicAccessDeniedException before anything is stored, when the topic refuses the caller
     */
    public UUID openSession(String topic, String target) {
        String topicId = AssistantSessions.topicOrDefault(topic);
        String normalizedTarget = AssistantSessions.targetOrNull(target);
        String organization = access.currentOrganization();
        topic(topicId).checkAccess(organization, normalizedTarget);
        return sessions.open(organization, access.subject(), topicId, normalizedTarget);
    }

    /** Opens a new design conversation for the caller. */
    public UUID openSession() {
        return openSession(DesignTopic.ID, null);
    }

    /** Runs one turn of a design conversation and returns the whole reply; see {@link #respond}. */
    public String respond(UUID sessionId, String message) {
        return respond(sessionId, null, null, message, delta -> { });
    }

    /** Runs one turn of a design conversation, streaming the reply to {@code onDelta}; see {@link #respond}. */
    public String respond(UUID sessionId, String message, Consumer<String> onDelta) {
        return respond(sessionId, null, null, message, onDelta);
    }

    /**
     * Runs one turn of the conversation, handing each piece of the reply to {@code onDelta} as the model produces it,
     * and returns the whole reply.
     *
     * @param topic  the topic the client believes the conversation has; {@code null} means design
     * @param target the target the client believes it has
     * @throws AssistantSessionNotFoundException before any model call, when the conversation is not the caller's, or is
     *                                           not of this topic and target
     * @throws UnknownAssistantTopicException    before any model call, when the conversation's topic is no longer offered
     * @throws com.processpuzzle.core.assist.TopicAccessDeniedException before any model call, when the topic refuses the caller
     * @throws AssistantNotConfiguredException   before any model call, when the organization has no AI subscription
     * @throws AssistantQuotaExceededException   before any model call, when the organization is out of turns or tokens
     */
    public String respond(UUID sessionId, String topic, String target, String message, Consumer<String> onDelta) {
        Caller caller = Caller.of(access);
        String topicId = AssistantSessions.topicOrDefault(topic);
        String normalizedTarget = AssistantSessions.targetOrNull(target);
        AssistantTopic assistantTopic = topic(topicId);
        assistantTopic.checkAccess(caller.organization(), normalizedTarget);
        quota.checkTurnAllowed(caller.organization());
        List<Message> history = sessions.history(sessionId, caller.organization(), caller.subject(), topicId, normalizedTarget);
        TopicTools tools = assistantTopic.tools(
            new TopicContext(caller.organization(), caller.subject(), caller.principal(), normalizedTarget));

        StringBuilder reply = new StringBuilder();
        TurnMetadata metadata = new TurnMetadata();
        ChatClient.ChatClientRequestSpec request = models.clientFor(caller.organization()).prompt()
            .system(assistantTopic.systemPrompt())
            .messages(history)
            .user(message);
        if (tools.callbacks() != null) {
            request = request.tools(tools.callbacks());
        }
        Iterable<ChatResponse> chunks = request.stream().chatResponse().toIterable();
        for (ChatResponse chunk : chunks) {
            String text = textOf(chunk);
            if (!text.isEmpty()) {
                reply.append(text);
                onDelta.accept(text);
            }
            metadata.take(chunk.getMetadata());
        }

        sessions.append(sessionId, caller.organization(), caller.subject(), message, reply.toString());
        audit.turn(new AssistantAuditLog.Turn(Instant.now(), caller.principal(), caller.organization(),
            metadata.model, metadata.promptTokens, metadata.completionTokens, tools.toolCalls().getAsInt(), topicId));
        quota.recordTurn(caller.organization(), metadata.totalTokens);
        return reply.toString();
    }

    private AssistantTopic topic(String id) {
        AssistantTopic topic = topics.get(id);
        if (topic == null) {
            throw new UnknownAssistantTopicException(id, topics.keySet());
        }
        return topic;
    }

    private static String textOf(ChatResponse chunk) {
        return chunk.getResult() == null ? "" : Objects.requireNonNullElse(chunk.getResult().getOutput().getText(), "");
    }

    /**
     * What the stream says about itself, gathered across its chunks: the model names itself on each, and the gateway
     * reports the tokens on the last one only, so the last non-empty usage is the turn's.
     */
    private static final class TurnMetadata {
        private String model;
        private Integer promptTokens;
        private Integer completionTokens;
        private long totalTokens;

        void take(ChatResponseMetadata chunk) {
            if (chunk.getModel() != null && !chunk.getModel().isEmpty()) {
                model = chunk.getModel();
            }
            Usage usage = chunk.getUsage();
            if (usage.getTotalTokens() > 0) {
                promptTokens = usage.getPromptTokens();
                completionTokens = usage.getCompletionTokens();
                totalTokens = usage.getTotalTokens();
            }
        }
    }
}
