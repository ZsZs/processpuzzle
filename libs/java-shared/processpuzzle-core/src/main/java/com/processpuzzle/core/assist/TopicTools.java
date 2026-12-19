package com.processpuzzle.core.assist;

import java.util.function.IntSupplier;

/**
 * The tools of one turn: an object whose {@code @Tool} methods the model may call, and how many calls it has made so
 * far, which the turn's audit record reports.
 *
 * @param callbacks the object carrying the {@code @Tool} methods, or {@code null} when the topic has no tools
 * @param toolCalls the number of tool calls made so far, refused and stopped ones included
 */
public record TopicTools(Object callbacks, IntSupplier toolCalls) {

    /** A topic that offers the model no tools. */
    public static TopicTools none() {
        return new TopicTools(null, () -> 0);
    }
}
