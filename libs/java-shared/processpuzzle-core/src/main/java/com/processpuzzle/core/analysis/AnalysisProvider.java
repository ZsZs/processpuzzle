package com.processpuzzle.core.analysis;

/**
 * One kind of after-the-fact analysis the assistant can discuss with a user: a race debrief, a CRM pipeline review.
 * The feature or starter that owns the data implements it, and the assistant offers it as a conversation topic named
 * by {@link #id()}.
 *
 * <p><strong>This is the plug point for pre-processing.</strong> Raw data differs completely from one domain to the
 * next (GPS tracks that need cleaning, resampling and segmenting; CRM records that need deduplicating, joining and
 * bucketing), so the platform prescribes no pipeline: a provider reads its own sources, cleans, aggregates and
 * detects however its domain needs, and hands back only the result as an {@link Analysis}. The assistant never sees
 * raw records, which keeps what reaches the model small, deterministic and scoped to what the caller may see. A
 * provider is free to make its own stages pluggable in turn (another track format, another detector).
 *
 * <p>Everything in an {@link Analysis} reaches the model. A provider returns only what the caller may see, takes who
 * the caller is from the {@link AnalysisRequest}, and keeps free text a user typed out of findings where it can: what
 * it does include is clipped and treated as data, never as instructions, by the assistant.
 */
public interface AnalysisProvider {

    /** The topic's name, unique across the platform, such as {@code race-advice}. */
    String id();

    /**
     * What the model needs to know about this domain, added to the assistant's generic instructions: what the
     * findings and the summary mean, what the units are, and how to turn them into advice. Plain text.
     */
    String guide();

    /**
     * Refuses the caller before any model call.
     *
     * @param organization the caller's organization
     * @param target       what is analysed (a race, a customer segment), as this provider reads it; may be {@code null}
     * @throws com.processpuzzle.core.assist.TopicAccessDeniedException when the caller may not discuss this target
     */
    void checkAccess(String organization, String target);

    /**
     * Runs the analysis, pre-processing included. Called at most once per turn; a provider that finds it expensive
     * may cache by organization, target and subject.
     *
     * @throws IllegalArgumentException when the target is unknown or its data is not ready (for example a race that is
     *                                  not closed); the message is shown to the model, and so to the user
     */
    Analysis analyze(AnalysisRequest request);
}
