package com.processpuzzle.core.analysis;

/**
 * Who asks for an analysis, and of what. Read once when the turn starts: a provider takes the caller from here and
 * never from anything the model supplies.
 *
 * @param organization the caller's organization
 * @param subject      the caller's stable identifier
 * @param principal    the caller as a person reads it
 * @param target       what is analysed, as the provider reads it; {@code null} when the topic has no target
 */
public record AnalysisRequest(String organization, String subject, String principal, String target) {
}
