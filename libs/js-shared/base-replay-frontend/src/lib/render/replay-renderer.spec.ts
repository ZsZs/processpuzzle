import { beforeEach, describe, expect, it, vi } from 'vitest';
import { buildScene } from '../domain/build-scene';
import { ReplayClock } from '../domain/replay-clock';
import { ReplayScene } from '../domain/scene.types';
import { provideReplayGlyph, provideReplayLayer, REPLAY_GLYPHS, REPLAY_LAYERS, ReplayLayer } from './replay-layer';
import { HIT_RADIUS_PX, ReplayRenderer } from './replay-renderer';
import { fakeContext } from './test-canvas';

function scene(): ReplayScene {
  return buildScene({
    frame: { kind: 'planar' },
    timeRange: { start: 0, end: 100_000 },
    actors: [
      { id: 'a', label: 'A', points: Array.from({ length: 101 }, (_, i) => ({ t: i * 1000, x: i * 2, y: 0 })) },
      { id: 'b', label: 'B', glyph: 'square', points: [{ t: 50_000, x: 0, y: 100 }, { t: 100_000, x: 100, y: 100 }] },
    ],
    features: [
      { id: 'mark', kind: 'point', label: 'M', points: [{ x: 10, y: 10 }] },
      { id: 'line', kind: 'line', points: [{ x: 0, y: 0 }, { x: 10, y: 10 }] },
      { id: 'late', kind: 'polygon', points: [{ x: 0, y: 0 }, { x: 5, y: 0 }, { x: 5, y: 5 }], validFrom: 60_000 },
    ],
    series: [{ id: 'wind', convention: 'from', samples: [{ t: 0, direction: 200, magnitude: 5 }] }],
  });
}

describe('ReplayRenderer', () => {
  let wall: number;
  let clock: ReplayClock;
  let canvas: HTMLCanvasElement;
  let rec: ReturnType<typeof fakeContext>;
  let renderer: ReplayRenderer;

  function create(extra: Partial<ConstructorParameters<typeof ReplayRenderer>[0]> = {}) {
    renderer = new ReplayRenderer({ canvas, scene: scene(), clock, ...extra });
    renderer.resize(800, 600, 2);
  }

  beforeEach(() => {
    wall = 0;
    clock = new ReplayClock(() => wall);
    clock.setRange(0, 100_000);
    rec = fakeContext();
    canvas = { getContext: () => rec.ctx, width: 0, height: 0 } as unknown as HTMLCanvasElement;
    create();
  });

  it('sizes the canvas in device pixels and scales the context', () => {
    expect(canvas.width).toBe(1600);
    expect(canvas.height).toBe(1200);
    renderer.render(0);
    expect(rec.calls.find((c) => c.name === 'setTransform')?.args).toEqual([2, 0, 0, 2, 0, 0]);
    expect(rec.count('clearRect')).toBe(1);
  });

  it('fails without a 2D context', () => {
    expect(() => new ReplayRenderer({ canvas: { getContext: () => null } as unknown as HTMLCanvasElement, scene: scene(), clock })).toThrow();
  });

  it('draws every built-in layer once, isolated by save and restore', () => {
    renderer.render(10_000);
    expect(rec.count('save') - rec.count('restore')).toBe(0);
    expect(renderer.layerIds()).toEqual(['features', 'trails', 'compare', 'actors', 'labels', 'direction']);
    // Actor a and its label, but b is not on the scene before 50 s.
    expect(rec.calls.filter((c) => c.name === 'fillText').map((c) => c.args[0])).toEqual(expect.arrayContaining(['M', 'A']));
    expect(rec.calls.filter((c) => c.name === 'fillText').map((c) => c.args[0])).not.toContain('B');
    expect(rec.calls.some((c) => c.name === 'fillText' && String(c.args[0]).startsWith('200°'))).toBe(true);
  });

  it('shows a feature only while it is valid and an actor only while it is present', () => {
    renderer.render(70_000);
    const texts = rec.calls.filter((c) => c.name === 'fillText').map((c) => c.args[0]);
    expect(texts).toContain('B');
    const polygons = rec.calls.filter((c) => c.name === 'closePath').length;
    renderer.render(10_000);
    expect(rec.calls.filter((c) => c.name === 'closePath').length - polygons).toBeLessThan(polygons);
  });

  it('draws trails in bands and not at all when the length is zero', () => {
    renderer.render(30_000);
    const withTrail = rec.count('stroke');
    renderer.setTrailSeconds(0);
    rec.calls.length = 0;
    renderer.render(30_000);
    expect(rec.count('stroke')).toBeLessThan(withTrail);
  });

  it('hides a layer on request and takes a replacement with the same id', () => {
    renderer.setLayerVisible('labels', false);
    renderer.render(10_000);
    expect(rec.calls.filter((c) => c.name === 'fillText').map((c) => c.args[0])).not.toContain('A');
    const draw = vi.fn();
    create({ layers: [{ id: 'actors', order: 5, draw }, { id: 'extra', order: 99, draw }] });
    expect(renderer.layerIds()).toEqual(['actors', 'features', 'trails', 'compare', 'labels', 'direction', 'extra']);
    renderer.render(0);
    expect(draw).toHaveBeenCalledTimes(2);
    expect(draw.mock.calls[0][1].samples).toHaveLength(2);
  });

  it('uses a named glyph, falling back to the arrow', () => {
    const draw = vi.fn();
    create({ glyphs: [{ id: 'square', draw }] });
    renderer.render(70_000);
    expect(draw).toHaveBeenCalledTimes(1);
    expect(draw.mock.calls[0][1].id).toBe('b');
    expect(draw.mock.calls[0][2]).toMatchObject({ selected: false, highlighted: false, stale: false });
  });

  it('marks selection and highlight in the glyph style', () => {
    const draw = vi.fn();
    create({ glyphs: [{ id: 'arrow', draw }] });
    renderer.select('a');
    renderer.highlight(['a']);
    renderer.render(10_000);
    expect(draw.mock.calls[0][2]).toMatchObject({ selected: true, highlighted: true });
  });

  it('flags an actor as stale across a gap in an otherwise dense track', () => {
    const draw = vi.fn();
    const dense = Array.from({ length: 11 }, (_, i) => ({ t: i * 1000, x: i, y: 0 }));
    const gappy = buildScene({ frame: { kind: 'planar' }, actors: [{ id: 'g', glyph: 'square', points: [...dense, { t: 100_000, x: 500, y: 0 }] }] });
    create({ scene: gappy, glyphs: [{ id: 'square', draw }] });
    renderer.render(5000);
    expect(draw.mock.calls[0][2].stale).toBe(false);
    renderer.render(50_000);
    expect(draw.mock.calls[1][2].stale).toBe(true);
  });

  it('hit-tests the nearest present actor', () => {
    renderer.fit(false);
    renderer.render(30_000);
    const s = renderer.sampleOf('a');
    expect(s?.present).toBe(true);
    const view = renderer.getView();
    const sx = 400 + ((s?.x ?? 0) - view.cx) * view.scale;
    const sy = 300 - ((s?.y ?? 0) - view.cy) * view.scale;
    expect(renderer.hitTest(sx + 3, sy - 2)).toBe('a');
    expect(renderer.hitTest(sx + HIT_RADIUS_PX + 40, sy)).toBeUndefined();
    expect(renderer.sampleOf('nope')).toBeUndefined();
  });

  it('fits the whole scene, jumping or easing until settled', () => {
    renderer.fit(false);
    const jumped = renderer.getView();
    expect(jumped.scale).toBeGreaterThan(0);
    clock.seek(70_000);
    renderer.fit(true);
    expect(renderer.getMode()).toBe('fit');
    for (let i = 0; i < 200 && renderer.getMode() === 'fit'; i++) renderer.frame();
    expect(renderer.getMode()).toBe('free');
    // The whole scene does not depend on the moment, so the fit is the same at every time.
    expect(renderer.getView().scale).toBeCloseTo(jumped.scale, 6);
  });

  it('follows an actor and lets the user zoom but not pan', () => {
    clock.seek(40_000);
    renderer.follow('a');
    for (let i = 0; i < 100; i++) renderer.frame();
    expect(renderer.getView().cx).toBeCloseTo(80, 0);
    const scale = renderer.getView().scale;
    renderer.zoomAt(2, 10, 10);
    expect(renderer.getView().scale).toBeCloseTo(scale * 2);
    expect(renderer.getMode()).toBe('follow');
    renderer.panBy(30, 0);
    expect(renderer.getMode()).toBe('free');
    renderer.follow(undefined);
    expect(renderer.getMode()).toBe('free');
  });

  it('does not follow an actor that is not on the scene', () => {
    renderer.follow('b');
    const before = renderer.getView();
    renderer.frame();
    expect(renderer.getView()).toEqual(before);
    renderer.follow('missing');
    renderer.frame();
    expect(renderer.getView().cx).toBe(before.cx);
  });

  it('zooms around the cursor when free, and fit hands over to free on zoom', () => {
    renderer.setView({ scale: 1, cx: 0, cy: 0 });
    renderer.zoomAt(2, 600, 300);
    expect(renderer.getView().cx).toBeCloseTo(100);
    renderer.fit(true);
    renderer.zoomAt(1.5, 0, 0);
    expect(renderer.getMode()).toBe('free');
  });

  it('orients the view from a series, a fixed angle or north', () => {
    renderer.setOrientation('series', undefined, 'wind');
    expect(renderer.getView().upBearing).toBeCloseTo(200);
    renderer.setOrientation('fixed', 45);
    expect(renderer.getView().upBearing).toBe(45);
    renderer.setOrientation('north-up');
    expect(renderer.getView().upBearing).toBe(0);
  });

  it('redraws only when something changed while paused', () => {
    renderer.frame();
    rec.calls.length = 0;
    renderer.frame();
    expect(rec.calls).toHaveLength(0);
    renderer.select('a');
    renderer.frame();
    expect(rec.count('clearRect')).toBe(1);
    rec.calls.length = 0;
    clock.play();
    wall += 16;
    renderer.frame();
    expect(rec.count('clearRect')).toBe(1);
  });

  it('runs its loop through the injected scheduler, outside the zone, until stopped', () => {
    const callbacks: (() => void)[] = [];
    const cancel = vi.fn();
    const outside = vi.fn();
    const runOutside = <T>(fn: () => T): T => {
      outside();
      return fn();
    };
    create({ runOutside, requestFrame: (cb) => callbacks.push(cb), cancelFrame: cancel });
    renderer.start();
    renderer.start();
    expect(outside).toHaveBeenCalledTimes(1);
    expect(callbacks).toHaveLength(1);
    callbacks[0]();
    expect(callbacks).toHaveLength(2);
    expect(rec.count('clearRect')).toBeGreaterThan(0);
    renderer.stop();
    renderer.stop();
    expect(cancel).toHaveBeenCalledTimes(1);
  });

  it('shows the direction of a series named by the caller and none for a scene without one', () => {
    renderer.setDirectionSeries('wind');
    renderer.render(0);
    const bare: ReplayScene = buildScene({ frame: { kind: 'planar' }, actors: [{ id: 'z', points: [{ t: 0, x: 0, y: 0 }, { t: 1, x: 1, y: 1 }] }] });
    create({ scene: bare });
    rec.calls.length = 0;
    renderer.render(0);
    expect(rec.calls.some((c) => c.name === 'fillText' && String(c.args[0]).includes('°'))).toBe(false);
  });
});

describe('layer and glyph providers', () => {
  it('provide multi tokens', () => {
    const layer: ReplayLayer = { id: 'x', order: 1, draw: () => undefined };
    expect(provideReplayLayer(layer)).toEqual({ provide: REPLAY_LAYERS, useValue: layer, multi: true });
    const glyph = { id: 'g', draw: () => undefined };
    expect(provideReplayGlyph(glyph)).toEqual({ provide: REPLAY_GLYPHS, useValue: glyph, multi: true });
  });
});
