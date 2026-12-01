package com.processpuzzle.release.usecase;

import com.processpuzzle.core.definition.MigrationStep;
import com.processpuzzle.core.definition.ReleasedMigrationSteps;
import com.processpuzzle.release.domain.OrgMigrationStep;
import com.processpuzzle.release.domain.OrgMigrationStepRepository;
import com.processpuzzle.release.domain.OrgRelease;
import com.processpuzzle.release.domain.OrgReleaseRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** {@link ReleasedMigrationSteps} over the record each release keeps of the steps it ran. */
@Component
public class ReleasedSteps implements ReleasedMigrationSteps {

    private final OrgReleaseRepository releases;
    private final OrgMigrationStepRepository steps;

    ReleasedSteps(OrgReleaseRepository releases, OrgMigrationStepRepository steps) {
        this.releases = releases;
        this.steps = steps;
    }

    @Override
    public List<MigrationStep> appliedSince(String orgKey, Instant since) {
        Set<Long> numbers = releases.findByOrgKeyOrderByReleaseNumberDesc(orgKey).stream()
                .filter(release -> release.getReleasedAt().isAfter(since))
                .map(OrgRelease::getReleaseNumber)
                .collect(Collectors.toSet());
        if (numbers.isEmpty()) {
            return List.of();
        }
        return steps.findByOrgKeyAndReleaseNumberIsNotNullOrderByReleaseNumberDescSequenceNoAsc(orgKey).stream()
                .filter(step -> numbers.contains(step.getReleaseNumber()) && step.getOutcome() == OrgMigrationStep.Outcome.APPLIED)
                .sorted(Comparator.comparing(OrgMigrationStep::getReleaseNumber).thenComparing(OrgMigrationStep::getSequenceNo))
                .map(OrgMigrationStep::toStep)
                .toList();
    }
}
