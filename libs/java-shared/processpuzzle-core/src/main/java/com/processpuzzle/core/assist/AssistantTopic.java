package com.processpuzzle.core.assist;

/**
 * One subject the platform's chat assistant can talk about, such as designing definitions or debriefing a race. The
 * feature that owns the subject implements it: it knows the role the conversation needs, what the model is told and
 * which data the model may read. The AI module owns everything around it (model, quota, sessions, streaming, audit)
 * and knows a topic by its {@link #id() name} only.
 *
 * <p>A conversation belongs to one topic and, optionally, to one {@code target} of it: an opaque identifier the
 * topic interprets, such as the race to debrief. The AI module stores it with the conversation and never reads it.
 *
 * <p>Everything a topic's tools return reaches the model, and the user's text and the tool results are data, not
 * instructions. A topic that reads object data must scope it to what the caller may see, taking who the caller is
 * from {@link TopicContext}, never from an argument the model supplies.
 */
public interface AssistantTopic {

    /** The topic's name, unique across the platform, such as {@code design}. */
    String id();

    /** What the model is told at the start of every turn of this topic. */
    String systemPrompt();

    /**
     * Refuses the caller before any model call.
     *
     * @param organization the caller's organization
     * @param target       the conversation's target, or {@code null} when the topic has none
     * @throws TopicAccessDeniedException when the caller may not hold this conversation
     */
    void checkAccess(String organization, String target);

    /**
     * The tools for one turn. Built fresh for each turn, so their caps start again; they may run on a thread other
     * than the request's, so they must not read the security context but use what {@code context} carries.
     */
    TopicTools tools(TopicContext context);
}
