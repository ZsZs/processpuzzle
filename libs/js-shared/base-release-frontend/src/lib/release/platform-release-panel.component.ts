import { ChangeDetectionStrategy, Component } from '@angular/core';
import { PlatformReleaseService } from './platform-release.service';
import { ReleasePanelComponent } from './release-panel.component';
import { ReleaseService } from './release.service';

/**
 * The release panel over the platform's own definitions rather than an organization's. The panel is the same one; only
 * the service its store reads and writes through is swapped, by providing it here, above the panel.
 */
@Component({
  selector: 'pp-platform-release-panel',
  standalone: true,
  imports: [ReleasePanelComponent],
  providers: [PlatformReleaseService, { provide: ReleaseService, useExisting: PlatformReleaseService }],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<pp-release-panel />`,
})
export class PlatformReleasePanelComponent {}
