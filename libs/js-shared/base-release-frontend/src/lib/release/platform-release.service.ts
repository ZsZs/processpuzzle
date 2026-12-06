import { Injectable } from '@angular/core';
import { platformRootOf } from '@processpuzzle/util';
import { ReleaseService } from './release.service';

/**
 * The release endpoints of the platform's own organization, `_global`: the same dry run, publish and history as an
 * organization's, over the platform's rules. A platform rule is a draft until this publishes it, and evaluation reads
 * released rules only.
 */
@Injectable()
export class PlatformReleaseService extends ReleaseService {
  constructor() {
    super();
    this.root = platformRootOf(this.root);
  }
}
