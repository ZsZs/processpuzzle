package com.processpuzzle.ai.assistant;

import com.processpuzzle.ai.domain.AssistantSession;
import com.processpuzzle.ai.domain.AssistantSessionMessage;
import com.processpuzzle.ai.domain.AssistantSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.transaction.annotation.Transactional;

/**
 * The conversations of the assistant, each about one topic and target: opened by one user, read back as the model's recent history, and
 * expired after a period without a message. A session is only ever visible to the user who opened it, within the
 * organization it was opened in.
 */
public class AssistantSessions {

    static final String USER = "user";
    static final String ASSISTANT = "assistant";

    private final AssistantSessionRepository sessions;
    private final Clock clock;
    private final int historyMessages;
    private final Duration idleTimeout;

    public AssistantSessions(AssistantSessionRepository sessions, Clock clock, int historyMessages, Duration idleTimeout) {
        this.sessions = sessions;
        this.clock = clock;
        this.historyMessages = historyMessages;
        this.idleTimeout = idleTimeout;
    }

    /** Opens a design conversation. */
    @Transactional
    public UUID open(String organization, String subject) {
        return open(organization, subject, DesignTopic.ID, null);
    }

    /**
     * Opens a conversation about one topic and, optionally, one target of it.
     *
     * @param topic  the topic's name; {@code null} means design
     * @param target what the topic's conversation is about; {@code null} or blank for none
     */
    @Transactional
    public UUID open(String organization, String subject, String topic, String target) {
        return sessions.save(new AssistantSession(organization, subject, topicOrDefault(topic), targetOrNull(target),
            Instant.now(clock))).getId();
    }

    /** The topic a request names, or design when it names none. */
    static String topicOrDefault(String topic) {
        return topic == null || topic.isBlank() ? DesignTopic.ID : topic.strip();
    }

    /** The target a request names, or null when it names none. */
    static String targetOrNull(String target) {
        return target == null || target.isBlank() ? null : target.strip();
    }

    /**
     * The most recent messages of the session, oldest first, for the model to read before the next message.
     *
     * @throws AssistantSessionNotFoundException when the session is not this user's in this organization, or is not
     *                                           a conversation of this topic and target
     */
    @Transactional(readOnly = true)
    public List<Message> history(UUID id, String organization, String subject, String topic, String target) {
        List<AssistantSessionMessage> messages = find(id, organization, subject, topic, target).getMessages();
        return messages.subList(Math.max(0, messages.size() - historyMessages), messages.size()).stream()
            .map(AssistantSessions::toSpring)
            .toList();
    }

    /** Records one exchange: the designer's message and the assistant's reply, both at the end of the session. */
    @Transactional
    public void append(UUID id, String organization, String subject, String userText, String replyText) {
        AssistantSession session = find(id, organization, subject);
        Instant now = Instant.now(clock);
        session.append(USER, clip(userText), now);
        session.append(ASSISTANT, clip(replyText), now);
    }

    /** Deletes the sessions idle for longer than the idle timeout, messages first, and reports how many sessions went. */
    @Transactional
    public int purgeIdle() {
        Instant cutoff = Instant.now(clock).minus(idleTimeout);
        sessions.deleteMessagesIdleBefore(cutoff);
        return sessions.deleteIdleBefore(cutoff);
    }

    private AssistantSession find(UUID id, String organization, String subject) {
        return sessions.findByIdAndOrgKeyAndOwnerSubject(id, organization, subject)
            .orElseThrow(() -> new AssistantSessionNotFoundException(id));
    }

    /** A session of another topic or target is as invisible as another user's: a conversation never changes subject. */
    private AssistantSession find(UUID id, String organization, String subject, String topic, String target) {
        AssistantSession session = find(id, organization, subject);
        boolean sameTopic = topicOrDefault(session.getTopic()).equals(topicOrDefault(topic));
        if (!sameTopic || !Objects.equals(targetOrNull(session.getTarget()), targetOrNull(target))) {
            throw new AssistantSessionNotFoundException(id);
        }
        return session;
    }

    private static Message toSpring(AssistantSessionMessage message) {
        return USER.equals(message.getRole()) ? new UserMessage(message.getText()) : new AssistantMessage(message.getText());
    }

    private static String clip(String text) {
        return text.length() <= AssistantSessionMessage.MAX_TEXT_LENGTH
            ? text
            : text.substring(0, AssistantSessionMessage.MAX_TEXT_LENGTH);
    }
}
