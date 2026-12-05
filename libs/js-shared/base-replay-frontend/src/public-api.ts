/*
 * Public API Surface of @processpuzzle/base-replay
 */
export * from './lib/domain/scene.types';
export { buildScene, toEpoch, ACTOR_PALETTE } from './lib/domain/build-scene';
export { LocalMercator } from './lib/domain/local-mercator';
export { bearingDeg, circularMeanDeg, distance, lerpAngleDeg, normalizeDeg, separation } from './lib/domain/geometry';
export { bracketIndex, emptySample, resampleTrack, sampleTrack, type ActorSample, type TrackCursor } from './lib/domain/track';
export { sampleSeries, sourceBearing, type SeriesValue } from './lib/domain/series';
export { CLOCK_PUBLISH_INTERVAL_MS, ReplayClock } from './lib/domain/replay-clock';
export * from './lib/domain/view';
export * from './lib/domain/entity-mapping';
export { generateSyntheticScene, seededRandom, type SyntheticSceneOptions } from './lib/domain/synthetic-scene';
export * from './lib/render/replay-layer';
export { ARROW_GLYPH, BUILTIN_GLYPHS, DOT_GLYPH, GLYPH_SIZE_PX } from './lib/render/builtin-layers';
export { ReplayRenderer, HIT_RADIUS_PX, type ReplayRendererOptions, type ViewMode } from './lib/render/replay-renderer';
export { BASE_REPLAY_TRANSLOCO_ALIAS, BASE_REPLAY_TRANSLOCO_SCOPE } from './lib/base-replay.i18n';
export { provideReplayWidgets } from './lib/base-replay.providers';
export { formatClock } from './lib/domain/format-clock';
export {
  ENTITIES_LOADER,
  provideReplaySceneLoader,
  REPLAY_SCENE_LOADERS,
  ReplayDataService,
  type ReplayDataRequest,
  type ReplaySceneLoader,
} from './lib/domain/replay-data.service';
export { TRACK_REPLAY_WIDGET, TRACK_REPLAY_WIDGET_REGISTRATION, provideTrackReplayWidget } from './lib/feature/track-replay/track-replay.widget';
// Type-only, so the component and the renderer stay out of the initial bundle; the widget loads them.
export type { ReplayEventSelection, TrackReplayComponent } from './lib/feature/track-replay/track-replay.component';
