import { Injectable, signal } from '@angular/core';

/** The element the user has selected on a canvas. `data` is whatever the feature's own panel needs to read it. */
export interface ModelerSelection {
  readonly kind: string;
  readonly id: string;
  readonly data?: unknown;
}

/**
 * What is selected on one modeler's canvas, for whatever fills the properties slot to read.
 *
 * Signals, because the selection is set from the canvas library's output event, outside the panel's own
 * change detection. Provided by the host of the modeler, for the reason given on `ModelerFilterService`.
 */
@Injectable()
export class ModelerSelectionService {
  private readonly current = signal<ModelerSelection | undefined>(undefined);

  readonly selection = this.current.asReadonly();

  select(selection: ModelerSelection): void {
    this.current.set(selection);
  }

  clear(): void {
    this.current.set(undefined);
  }
}
