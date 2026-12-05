import { describe, expect, it } from 'vitest';
import { LocalMercator } from './local-mercator';
import { applyMatrix, MAX_TILE_ZOOM, tileMatrix, tileRect, tileZoomFor, tilesCovering, TILE_PIXELS, visibleTileCoords } from './tile-math';
import { ViewState, Viewport, worldToScreen } from './view';

const ORIGIN = { lat: 46.95, lon: 17.89 };
const VIEWPORT: Viewport = { width: 800, height: 600 };
const projection = new LocalMercator(ORIGIN);

describe('tileZoomFor', () => {
  it('picks the zoom at which a tile is about 256 pixels', () => {
    const z = tileZoomFor(projection, 1);
    const pixels = (projection.tileSize(z) * 1) as number;
    expect(Math.abs(Math.log2(pixels / TILE_PIXELS))).toBeLessThanOrEqual(0.5);
  });

  it('zooms in as the view zooms in, and stays within the served range', () => {
    expect(tileZoomFor(projection, 4)).toBeGreaterThan(tileZoomFor(projection, 1));
    expect(tileZoomFor(projection, 1e9)).toBe(MAX_TILE_ZOOM);
    expect(tileZoomFor(projection, 1e-9)).toBe(0);
    expect(tileZoomFor(projection, Number.NaN)).toBe(0);
  });
});

describe('tile coverage', () => {
  it('finds the tile that holds the origin', () => {
    const z = 14;
    const tiles = tilesCovering(projection, { minX: -1, minY: -1, maxX: 1, maxY: 1 }, z);
    expect(tiles).toHaveLength(1);
    const { tx, ty } = projection.localToTile(0, 0, z);
    expect(tiles[0]).toEqual({ z, x: Math.floor(tx), y: Math.floor(ty) });
  });

  it('covers a view with the tiles it shows, and clips to the map', () => {
    const view: ViewState = { cx: 0, cy: 0, scale: 0.5, upBearing: 0 };
    const tiles = visibleTileCoords(projection, view, VIEWPORT);
    expect(tiles.length).toBeGreaterThan(1);
    const n = 2 ** tiles[0].z;
    for (const tile of tiles) {
      expect(tile.x).toBeGreaterThanOrEqual(0);
      expect(tile.x).toBeLessThan(n);
      expect(tile.y).toBeLessThan(n);
    }
    expect(tilesCovering(projection, { minX: -1e9, minY: -1e9, maxX: 1e9, maxY: 1e9 }, 1)).toHaveLength(4);
  });
});

describe('tile alignment', () => {
  it('places a tile image exactly where its metres are on the screen, unrotated and rotated', () => {
    const z = 15;
    const tile = projection.localToTile(0, 0, z);
    const coord = { z, x: Math.floor(tile.tx), y: Math.floor(tile.ty) };
    const rect = tileRect(projection, coord);
    for (const upBearing of [0, 37]) {
      const view: ViewState = { cx: 10, cy: -20, scale: 2, upBearing };
      const m = tileMatrix(projection, coord, view, VIEWPORT, 1);
      const topLeft = worldToScreen(view, VIEWPORT, rect.left, rect.top);
      const bottomRight = worldToScreen(view, VIEWPORT, rect.left + rect.side, rect.top - rect.side);
      const drawnTopLeft = applyMatrix(m, 0, 0);
      const drawnBottomRight = applyMatrix(m, TILE_PIXELS, TILE_PIXELS);
      expect(drawnTopLeft.x).toBeCloseTo(topLeft.x, 6);
      expect(drawnTopLeft.y).toBeCloseTo(topLeft.y, 6);
      expect(drawnBottomRight.x).toBeCloseTo(bottomRight.x, 6);
      expect(drawnBottomRight.y).toBeCloseTo(bottomRight.y, 6);
    }
  });

  it('scales the matrix by the device pixel ratio', () => {
    const coord = { z: 12, x: 2100, y: 1400 };
    const view: ViewState = { cx: 0, cy: 0, scale: 1, upBearing: 0 };
    const one = tileMatrix(projection, coord, view, VIEWPORT, 1);
    const two = tileMatrix(projection, coord, view, VIEWPORT, 2);
    two.forEach((value, i) => expect(value).toBeCloseTo(one[i] * 2, 9));
  });
});
