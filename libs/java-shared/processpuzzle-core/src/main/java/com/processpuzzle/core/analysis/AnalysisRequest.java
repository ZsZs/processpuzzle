package com.processpuzzle.core.analysis;

import java.util.Set;

/**
 * Who asks for an analysis, and of what. Read once when the turn starts: a provider takes the caller from here and
 * never from anything the model supplies.
 *
 * @param organization the caller's organization
 * @param subject      the caller's stable identifier
 * @param principal    the caller as a person reads it
 * @param roles        the roles the caller's token grants, read when the turn starts: the analysis may run on a thread
 *                     that has no security context, so a provider that gives a role extra rights reads it here
 * @param target       what is analysed, as the provider reads it; {@code null} when the topic has no target
 */
public record AnalysisRequest(String organization, String subject, String principal, Set<String> roles, String target) {

    public AnalysisRequest {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    /** A request from a caller with no roles. */
    public AnalysisRequest(String organization, String subject, String principal, String target) {
        this(organization, subject, principal, Set.of(), target);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
