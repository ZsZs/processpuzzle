import { computed, Injectable, signal } from '@angular/core';
import { DEFAULT_FOCUS_DEPTH, ModelerFilterState } from './modeler-filter';

/**
 * The filter state of one open modeler, as signals.
 *
 * Provided by the *host* of a modeler, not by the shell: the canvas is projected into the shell, and a
 * projected component resolves its injector in the host's template, where a provider of the shell's would
 * not be found. One instance per modeler, so two modelers open side by side never share a filter.
 */
@Injectable()
export class ModelerFilterService {
  private readonly hidden = signal<ReadonlySet<string>>(new Set());
  private readonly focus = signal<string | null>(null);
  private readonly depth = signal(DEFAULT_FOCUS_DEPTH);

  readonly state = computed<ModelerFilterState>(() => ({ hiddenKinds: this.hidden(), focusId: this.focus(), focusDepth: this.depth() }));

  toggleKind(kind: string): void {
    this.hidden.update((current) => {
      const next = new Set(current);
      if (!next.delete(kind)) next.add(kind);
      return next;
    });
  }

  focusOn(id: string): void {
    this.focus.set(id);
  }

  clearFocus(): void {
    this.focus.set(null);
  }

  /** At least one edge: a focus with no reach would show the element alone. */
  setFocusDepth(depth: number): void {
    this.depth.set(Math.max(1, Math.floor(depth)));
  }

  reset(): void {
    this.hidden.set(new Set());
    this.focus.set(null);
    this.depth.set(DEFAULT_FOCUS_DEPTH);
  }
}
