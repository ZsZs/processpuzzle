package com.processpuzzle.ai.assistant;

import com.processpuzzle.core.assist.TopicAccessDeniedException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * One assistant turn over HTTP, streamed as server-sent events: {@code session} names the conversation the turn belongs
 * to, {@code delta} carries each piece of the answer as the model produces it, {@code reply} the whole answer once it
 * is complete, then {@code done}. A failure becomes an {@code error} event rather than a broken stream. A turn without
 * a session opens a new conversation, about the topic and target the request names (design, with no target, when it
 * names none); a turn in an existing session must name the same topic and target, or the session is not found.
 *
 * <p>The turn runs on the request thread, which is what lets the events go out as they happen: Spring MVC flushes an
 * emitter's events as they are sent once the handler has returned it, and buffers the ones sent before. Only exists
 * when the assistant is enabled.
 */
@RestController
@ConditionalOnProperty(prefix = "processpuzzle.ai.assistant", name = "enabled", havingValue = "true")
public class AssistantEndpoint {

    static final int MAX_MESSAGE_LENGTH = 4000;
    static final int MAX_TOPIC_LENGTH = 63;
    static final int MAX_TARGET_LENGTH = 200;
    private static final Duration TURN_TIMEOUT = Duration.ofMinutes(3);

    private final TopicAssistant assistant;
    private final AssistantAccess access;

    public AssistantEndpoint(TopicAssistant assistant, AssistantAccess access) {
        this.assistant = assistant;
        this.access = access;
    }

    @PostMapping(value = "/organizations/{orgKey}/assistant/turns",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter turn(@PathVariable String orgKey, @RequestBody TurnRequest request) {
        if (!orgKey.equals(access.currentOrganization())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The caller acts for another organization");
        }
        String message = request == null ? null : request.message();
        if (message == null || message.isBlank() || message.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "The message must be between 1 and %d characters".formatted(MAX_MESSAGE_LENGTH));
        }

        if (tooLong(request.topic(), MAX_TOPIC_LENGTH) || tooLong(request.target(), MAX_TARGET_LENGTH)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "The topic may have %d characters and the target %d at most".formatted(MAX_TOPIC_LENGTH, MAX_TARGET_LENGTH));
        }

        SseEmitter emitter = new SseEmitter(TURN_TIMEOUT.toMillis());
        try {
            UUID session = request.sessionId() == null
                ? assistant.openSession(request.topic(), request.target()) : request.sessionId();
            send(emitter, "session", session.toString());
            String reply = assistant.respond(session, request.topic(), request.target(), message,
                delta -> send(emitter, "delta", delta));
            send(emitter, "reply", reply);
            send(emitter, "done", "");
        } catch (TopicAccessDeniedException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The caller may not hold this conversation");
        } catch (UnknownAssistantTopicException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such assistant topic");
        } catch (AssistantQuotaExceededException e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "The organization has used up its assistant limit for today");
        } catch (AssistantNotConfiguredException e) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                "The organization has no AI subscription; an administrator has to set one up");
        } catch (AssistantSessionNotFoundException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such assistant session");
        } catch (UncheckedIOException e) {
            emitter.completeWithError(e.getCause());
            return emitter;
        } catch (RuntimeException e) {
            sendError(emitter);
        }
        emitter.complete();
        return emitter;
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    /** Sends one event; a client that went away surfaces as {@link UncheckedIOException}, which ends the turn. */
    private static void send(SseEmitter emitter, String name, String data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void sendError(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("error").data("The assistant could not complete this turn."));
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }

    /**
     * The user's message for one turn, and the conversation it continues; no conversation opens a new one, about the
     * topic (design when absent) and target (none when absent) named here.
     */
    public record TurnRequest(String message, UUID sessionId, String topic, String target) {
    }
}
