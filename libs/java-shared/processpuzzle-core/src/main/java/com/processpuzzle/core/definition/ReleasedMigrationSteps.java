package com.processpuzzle.core.definition;

import java.time.Instant;
import java.util.List;

/**
 * The migration steps an organization's releases ran, for server-side code that turns the history into a file: the
 * export of a starter writes the steps its workbench ran since the installed version as the migration to the next
 * one. Implemented by base-release; a host without it exports no migration.
 */
public interface ReleasedMigrationSteps {

    /**
     * The steps that releases made after {@code since} applied, in release order and, within a release, in the order the
     * release ran them. A step the release skipped did nothing to the data and is not listed. Read only.
     */
    List<MigrationStep> appliedSince(String orgKey, Instant since);
}
