package com.processpuzzle.release.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.release.domain.OrgMigrationStep;
import com.processpuzzle.release.domain.OrgMigrationStepRepository;
import com.processpuzzle.release.domain.OrgRelease;
import com.processpuzzle.release.domain.OrgReleaseRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReleasedStepsTest {

    private static final Instant INSTALLED = Instant.parse("2026-11-01T10:00:00Z");

    private final OrgReleaseRepository releases = mock(OrgReleaseRepository.class);
    private final OrgMigrationStepRepository steps = mock(OrgMigrationStepRepository.class);
    private final ReleasedSteps released = new ReleasedSteps(releases, steps);

    @Test
    void onlyAppliedStepsOfReleasesAfterTheInstallAreListedInReleaseOrder() {
        when(releases.findByOrgKeyOrderByReleaseNumberDesc("acme")).thenReturn(List.of(
                release(3, "2026-11-20T10:00:00Z"), release(2, "2026-11-10T10:00:00Z"), release(1, "2026-10-01T10:00:00Z")));
        OrgMigrationStep late = step(3, 0, "b", OrgMigrationStep.Outcome.APPLIED);
        OrgMigrationStep early = step(2, 1, "a2", OrgMigrationStep.Outcome.APPLIED);
        OrgMigrationStep first = step(2, 0, "a1", OrgMigrationStep.Outcome.APPLIED);
        OrgMigrationStep skipped = step(2, 2, "skipped", OrgMigrationStep.Outcome.SKIPPED);
        OrgMigrationStep before = step(1, 0, "old", OrgMigrationStep.Outcome.APPLIED);
        when(steps.findByOrgKeyAndReleaseNumberIsNotNullOrderByReleaseNumberDescSequenceNoAsc("acme"))
                .thenReturn(List.of(late, early, first, skipped, before));

        assertThat(released.appliedSince("acme", INSTALLED)).extracting(MigrationStep::subject).containsExactly("a1", "a2", "b");
    }

    @Test
    void noReleaseSinceMeansNoSteps() {
        when(releases.findByOrgKeyOrderByReleaseNumberDesc("acme")).thenReturn(List.of(release(1, "2026-10-01T10:00:00Z")));

        assertThat(released.appliedSince("acme", INSTALLED)).isEmpty();
    }

    private static OrgRelease release(long number, String at) {
        return new OrgRelease("acme", number, Instant.parse(at), "alice");
    }

    private static OrgMigrationStep step(long release, int sequence, String subject, OrgMigrationStep.Outcome outcome) {
        OrgMigrationStep step = new OrgMigrationStep("acme", sequence,
                new MigrationStep(null, "entity", "inv-item", "renameAttribute", subject, Map.of("to", "x")));
        step.releasedIn(release, outcome, 1L, null);
        return step;
    }
}
