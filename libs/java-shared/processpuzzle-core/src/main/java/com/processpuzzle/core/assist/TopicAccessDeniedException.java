package com.processpuzzle.core.assist;

/** The caller may not hold a conversation of a topic, or about its target. */
public class TopicAccessDeniedException extends RuntimeException {

    public TopicAccessDeniedException(String message) {
        super(message);
    }
}
