package com.processpuzzle.core.definition;

import java.util.List;

/**
 * What the next release of an organization would find, for server-side code that has to know before it writes: an import
 * of definitions into the draft refuses to merge into unreleased work, and shows the release problems its result would
 * have. Implemented by base-release; a host without it cannot preview, and the import then goes without that part.
 */
public interface ReleasePreview {

    /** Every definition whose draft differs from its released row. Read only. */
    List<PendingChange> pendingChanges(String orgKey);

    /** The problems the next release would have on the drafts as they are now, queued steps not run. Read only. */
    List<ReleaseProblem> problemsNow(String orgKey);

    /** How many migration steps are queued for the next release. Read only. */
    int pendingSteps(String orgKey);

    /**
     * The problems the next release would have on the data as the pending migration steps leave it. <b>Writes</b>: it
     * runs those steps, so the caller must call it inside a transaction it rolls back.
     */
    List<ReleaseProblem> problemsAfter(String orgKey);
}
