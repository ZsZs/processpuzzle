package com.processpuzzle.release.usecase;

import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ReleasePreview;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.release.domain.OrgMigrationStepRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/** {@link ReleasePreview} over the release planner, without a principal's design rights: for code that has made its own check. */
@Component
public class PreviewRelease implements ReleasePreview {

    private final ReleasePlanner planner;
    private final MigratingPlanner migratingPlanner;
    private final OrgMigrationStepRepository stepRepository;

    PreviewRelease(ReleasePlanner planner, MigratingPlanner migratingPlanner, OrgMigrationStepRepository stepRepository) {
        this.planner = planner;
        this.migratingPlanner = migratingPlanner;
        this.stepRepository = stepRepository;
    }

    @Override
    public List<PendingChange> pendingChanges(String orgKey) {
        return planner.plan(orgKey).changes();
    }

    @Override
    public List<ReleaseProblem> problemsNow(String orgKey) {
        return planner.plan(orgKey).problems();
    }

    @Override
    public int pendingSteps(String orgKey) {
        return stepRepository.findByOrgKeyAndReleaseNumberIsNullOrderBySequenceNoAsc(orgKey).size();
    }

    @Override
    public List<ReleaseProblem> problemsAfter(String orgKey) {
        return migratingPlanner.plan(orgKey).pending().problems();
    }
}
