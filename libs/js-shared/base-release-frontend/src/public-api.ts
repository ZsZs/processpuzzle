/*
 * Public API Surface of @processpuzzle/base-release
 */
export { BASE_RELEASE_TRANSLATION_SOURCE, BASE_RELEASE_TRANSLOCO_SCOPE } from './lib/base-release.i18n';
export { BASE_RELEASE_ROUTES } from './lib/base-release.routes';
export { PLATFORM_RELEASE_ROUTES } from './lib/platform-release.routes';
export { PlatformReleasePanelComponent } from './lib/release/platform-release-panel.component';
export { PlatformReleaseService } from './lib/release/platform-release.service';
export { ReleasePanelComponent } from './lib/release/release-panel.component';
export { ReleaseService } from './lib/release/release.service';
export type { PublishOutcome } from './lib/release/release.service';
export { ProblemResolutionComponent } from './lib/release/problem-resolution.component';
export { inputValue, isComplete, resolvedStep } from './lib/release/release';
export type { MigrationStep, MigrationStepOutcome, PendingChange, PendingRelease, ProblemResolution, Release, ReleaseItem, ReleaseProblem, ResolutionInputKind } from './lib/release/release';
