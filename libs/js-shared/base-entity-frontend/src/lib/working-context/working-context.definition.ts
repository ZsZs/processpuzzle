import { type EnvironmentProviders, InjectionToken, makeEnvironmentProviders } from '@angular/core';

/**
 * Metadata of a **working context**: an entity the user picks once and then works inside, instead of passing
 * through List → Form on every visit. Nothing in the platform knows what the entity is — a Customer, a Warehouse,
 * an Order — it only reads this declaration.
 *
 * See `docs/active-entity-concept/working-context-spec.md`.
 */
export interface WorkingContextDefinition {
  /** The context's name, and its URL segment: `ctx/<name>/<id>/...`. Lower-case, no slashes. */
  name: string;
  /** Entity type acting as the context root. Any entity with a registered descriptor and store may be named. */
  entityName: string;
  /**
   * True for a **context object**: the entity is an aggregate whose own URL carries the context (`<aggregate>/<id>/<embedded>/list`),
   * derived from its descriptor's `canContextObject` rather than declared. Such a context has no `ctx` segment, parent or base path.
   */
  aggregate?: boolean;
  /**
   * True for a **context row**: the context is one row of an embedded entity, picked inside its `parent` context and read from
   * that context's payload — it has no store, state machine or list of its own. Always `aggregate`: its URL carries the row's key
   * (`<aggregate>/<id>/<part>/<row key>/<its part>/list`), derived from the descriptor's `canContextObject`.
   */
  row?: boolean;
  /** A parent context. Selecting another parent clears this context, because its routes nest below the parent's. */
  parent?: string;
  /**
   * Absolute path the `ctx/<name>` routes are mounted under, for selecting from a screen outside them — the
   * entity's own list. Inside a context route the URL already says where it is, and that wins.
   */
  basePath?: string;
  picker?: WorkingContextPicker;
  display?: WorkingContextDisplay;
  /**
   * Conditions on the **active** entity that make switching away from it — or clearing it — ask first. Keys are
   * attribute names; `state` names the entity's STATE attribute when it has no attribute of that name. A value
   * may be a list of alternatives. `{ state: 'Running' }`.
   */
  confirmSwitchWhen?: Record<string, unknown>;
  /** `url-local-storage` (default) restores the last context when a context view is opened without one. */
  persist?: WorkingContextPersistence;
}

export type WorkingContextPersistence = 'url' | 'url-local-storage';

export interface WorkingContextPicker {
  /** Attributes the picker's search matches against; the entity's title attribute when omitted. */
  searchFields?: string[];
  /** How many recently active entities the picker offers on top. Default 3; 0 turns the section off. */
  recent?: number;
}

/** What the status bar shows of the active entity. Templates use `{{attr}}` / `{{attr.nested}}` placeholders. */
export interface WorkingContextDisplay {
  /** The crumb's text; the entity's title attribute when omitted. */
  label?: string;
  /** Attribute rendered as a badge; `state` names the STATE attribute, as in {@link WorkingContextDefinition.confirmSwitchWhen}. */
  badge?: string;
  /** A second, quieter piece of text after the label — the current step, say. */
  extra?: string;
}

export const DEFAULT_RECENT_CONTEXTS = 3;

export const WORKING_CONTEXT_DEFINITIONS = new InjectionToken<WorkingContextDefinition[][]>('WORKING_CONTEXT_DEFINITIONS', { factory: () => [] });

/**
 * Declares working contexts. May be called more than once — an application and each module it mounts can
 * contribute their own — and the declarations add up.
 */
export function provideWorkingContexts(...definitions: WorkingContextDefinition[]): EnvironmentProviders {
  return makeEnvironmentProviders([{ provide: WORKING_CONTEXT_DEFINITIONS, useValue: definitions, multi: true }]);
}
