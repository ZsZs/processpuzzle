package com.processpuzzle.release.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.PendingChange;
import com.processpuzzle.core.definition.ReleaseProblem;
import com.processpuzzle.release.domain.OrgMigrationStep;
import com.processpuzzle.release.domain.OrgMigrationStepRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreviewReleaseTest {

    private final ReleasePlanner planner = mock(ReleasePlanner.class);
    private final MigratingPlanner migratingPlanner = mock(MigratingPlanner.class);
    private final OrgMigrationStepRepository steps = mock(OrgMigrationStepRepository.class);
    private final PreviewRelease preview = new PreviewRelease(planner, migratingPlanner, steps);

    @Test
    void pendingChangesAreTheReleasePlansChanges() {
        PendingChange change = new PendingChange("entity", "boat", PendingChange.Change.CHANGED, "{}");
        when(planner.plan("acme")).thenReturn(new PendingRelease(List.of(change), List.of()));

        assertThat(preview.pendingChanges("acme")).containsExactly(change);
    }

    @Test
    void pendingStepsAreCountedNotRun() {
        when(steps.findByOrgKeyAndReleaseNumberIsNullOrderBySequenceNoAsc("acme"))
                .thenReturn(List.of(mock(OrgMigrationStep.class), mock(OrgMigrationStep.class)));

        assertThat(preview.pendingSteps("acme")).isEqualTo(2);
    }

    @Test
    void theProblemsAfterAreThoseOfThePlanOnTheMigratedData() {
        ReleaseProblem problem = ReleaseProblem.error("entity", "boat", "x.y", "attribute lost");
        when(migratingPlanner.plan("acme")).thenReturn(new MigratingPlanner.Planned(
                new PendingRelease(List.of(), List.of(problem)), List.of()));

        assertThat(preview.problemsAfter("acme")).containsExactly(problem);
    }

    @Test
    void theProblemsNowAreThoseOfThePlanWithoutRunningAnyStep() {
        ReleaseProblem problem = ReleaseProblem.error("module", "boat", "x.y", "shows a lost attribute");
        when(planner.plan("acme")).thenReturn(new PendingRelease(List.of(), List.of(problem)));

        assertThat(preview.problemsNow("acme")).containsExactly(problem);
    }
}
