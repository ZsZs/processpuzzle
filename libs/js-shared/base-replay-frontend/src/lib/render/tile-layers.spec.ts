import { describe, expect, it, vi } from 'vitest';
import { buildScene } from '../domain/build-scene';
import { ReplayFrame } from './replay-layer';
import { fakeContext } from './test-canvas';
import { attributionLayer, compareLayer, TileCache, tileUrl, tilesLayer } from './tile-layers';

/** An image stand-in that the test completes by hand. */
class FakeImage {
  crossOrigin = '';
  src = '';
  onload: (() => void) | null = null;
  onerror: (() => void) | null = null;
}

function frame(overrides: Partial<ReplayFrame> = {}): ReplayFrame {
  const scene = buildScene({
    frame: { kind: 'geo', origin: { lat: 46.95, lon: 17.89 } },
    actors: [
      { id: 'a', points: [{ t: 0, lat: 46.95, lon: 17.89 }, { t: 10_000, lat: 46.951, lon: 17.89 }] },
      { id: 'b', points: [{ t: 0, lat: 46.95, lon: 17.9 }] },
    ],
  });
  return {
    scene,
    time: 0,
    view: { cx: 0, cy: 0, scale: 0.5, upBearing: 0 },
    viewport: { width: 800, height: 600 },
    samples: scene.actors.map((_, i) => ({ present: true, x: i * 100, y: 0, heading: 0, speed: 0, stale: false })),
    selectedId: 'a',
    highlightIds: new Set(),
    compareId: 'b',
    pixelRatio: 1,
    trailMs: 0,
    toScreen: (x: number, y: number) => ({ x: 400 + x, y: 300 - y }),
    ...overrides,
  };
}

describe('TileCache', () => {
  it('requests a tile once and returns it only after it loads', () => {
    const images: FakeImage[] = [];
    const onReady = vi.fn();
    const cache = new TileCache(onReady, () => {
      const image = new FakeImage();
      images.push(image);
      return image as unknown as HTMLImageElement;
    });
    expect(cache.ready('u/1')).toBeUndefined();
    expect(cache.ready('u/1')).toBeUndefined();
    expect(images).toHaveLength(1);
    expect(images[0].src).toBe('u/1');
    expect(images[0].crossOrigin).toBe('anonymous');
    images[0].onload?.();
    expect(onReady).toHaveBeenCalledOnce();
    expect(cache.ready('u/1')).toBe(images[0]);
  });

  it('does not ask again for a tile that failed', () => {
    const images: FakeImage[] = [];
    const cache = new TileCache(() => undefined, () => {
      const image = new FakeImage();
      images.push(image);
      return image as unknown as HTMLImageElement;
    });
    cache.ready('broken');
    images[0].onerror?.();
    expect(cache.ready('broken')).toBeUndefined();
    expect(images).toHaveLength(1);
  });

  it('evicts the least recently used tile past its limit', () => {
    const cache = new TileCache(() => undefined, () => new FakeImage() as unknown as HTMLImageElement, 2);
    cache.ready('a');
    cache.ready('b');
    cache.ready('a');
    cache.ready('c');
    expect(cache.size).toBe(2);
  });
});

describe('tileUrl', () => {
  it('fills the z, x and y placeholders', () => {
    expect(tileUrl('https://t/{z}/{x}/{y}.png', 14, 8800, 5600)).toBe('https://t/14/8800/5600.png');
  });
});

describe('tilesLayer', () => {
  it('draws the loaded tiles, each with its own transform, and leaves the rest empty', () => {
    const images: FakeImage[] = [];
    const cache = new TileCache(() => undefined, () => {
      const image = new FakeImage();
      images.push(image);
      return image as unknown as HTMLImageElement;
    });
    const layer = tilesLayer('https://t/{z}/{x}/{y}.png', { lat: 46.95, lon: 17.89 }, cache);
    expect(layer.id).toBe('tiles');
    expect(layer.order).toBe(0);

    const rec = fakeContext();
    layer.draw(rec.ctx, frame());
    expect(images.length).toBeGreaterThan(0);
    expect(rec.count('drawImage')).toBe(0);

    images.forEach((image) => image.onload?.());
    rec.calls.length = 0;
    layer.draw(rec.ctx, frame());
    expect(rec.count('drawImage')).toBe(images.length);
    expect(rec.count('setTransform')).toBe(images.length);
  });

  it('draws nothing for a scene that has no origin', () => {
    const cache = new TileCache(() => undefined, () => new FakeImage() as unknown as HTMLImageElement);
    const layer = tilesLayer('x', { lat: 0, lon: 0 }, cache);
    const rec = fakeContext();
    layer.draw(rec.ctx, frame({ scene: buildScene({ frame: { kind: 'planar' }, actors: [] }) }));
    expect(rec.count('drawImage')).toBe(0);
  });
});

describe('attributionLayer', () => {
  it('writes the attribution in the bottom-right corner, above the other layers', () => {
    const layer = attributionLayer('© Example');
    expect(layer.order).toBe(70);
    const rec = fakeContext();
    layer.draw(rec.ctx, frame());
    expect(rec.calls.find((c) => c.name === 'fillText')?.args[0]).toBe('© Example');
  });
});

describe('compareLayer', () => {
  it('draws a line to the compared actor while both are on the scene', () => {
    const rec = fakeContext();
    compareLayer().draw(rec.ctx, frame());
    expect(rec.count('moveTo')).toBe(1);
    expect(rec.count('lineTo')).toBe(1);
  });

  it('draws nothing without a selection, without a comparison, or when one is absent', () => {
    const rec = fakeContext();
    compareLayer().draw(rec.ctx, frame({ compareId: undefined }));
    compareLayer().draw(rec.ctx, frame({ selectedId: undefined }));
    compareLayer().draw(rec.ctx, frame({ samples: [{ present: true, x: 0, y: 0, heading: 0, speed: 0, stale: false }, { present: false, x: 0, y: 0, heading: 0, speed: 0, stale: false }] }));
    expect(rec.count('moveTo')).toBe(0);
  });
});
