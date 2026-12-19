package com.processpuzzle.core.assist;

/**
 * Who is running a turn, and what the conversation is about, read once when the turn starts.
 *
 * @param organization the caller's organization
 * @param subject      the caller's stable identifier
 * @param principal    the caller as a person reads it, for the audit trail
 * @param target       the conversation's target, or {@code null} when the topic has none
 */
public record TopicContext(String organization, String subject, String principal, String target) {
}
