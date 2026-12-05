/**
 * Transloco scope of this library. The translations live in
 * `libs/js-shared/base-replay-frontend/src/assets/i18n/base_replay/*.json` and are published with the package; a
 * consuming application copies them to `assets/i18n/base_replay` (see the testbed's `project.json`).
 *
 * The alias is spelled out wherever the scope is registered: transloco camel-cases the default alias, which would
 * turn `base_replay` into `baseReplay` and silently miss every key.
 */
export const BASE_REPLAY_TRANSLOCO_SCOPE = 'base_replay';

/** The alias to register {@link BASE_REPLAY_TRANSLOCO_SCOPE} with, and the prefix of every key in it. */
export const BASE_REPLAY_TRANSLOCO_ALIAS = 'base_replay';
