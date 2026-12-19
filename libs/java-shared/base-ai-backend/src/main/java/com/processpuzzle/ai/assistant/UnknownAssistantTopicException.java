package com.processpuzzle.ai.assistant;

import java.util.Set;

/** No topic of the assistant has the requested name. */
public class UnknownAssistantTopicException extends RuntimeException {

    public UnknownAssistantTopicException(String topic, Set<String> known) {
        super("No assistant topic '%s'; known topics: %s".formatted(topic, known));
    }
}
