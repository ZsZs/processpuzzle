import { LocalMercator } from './local-mercator';
import { Bounds, Point2 } from './scene.types';
import { ViewState, Viewport, visibleBounds, worldToScreenMatrix } from './view';

/** The zoom levels a map provider serves. */
export const MIN_TILE_ZOOM = 0;
export const MAX_TILE_ZOOM = 19;
/** The side of one tile image in pixels. */
export const TILE_PIXELS = 256;

export interface TileCoord {
  readonly z: number;
  readonly x: number;
  readonly y: number;
}

/**
 * The zoom at which one tile is about {@link TILE_PIXELS} pixels on screen at the view's scale. Not rounded to the
 * whole screen: a tile drawn a little larger or smaller than its pixel size is still sharper than a coarser zoom.
 */
export function tileZoomFor(projection: LocalMercator, scale: number): number {
  const earthSpan = projection.tileSize(0);
  const raw = Math.round(Math.log2((earthSpan * scale) / TILE_PIXELS));
  return Math.min(MAX_TILE_ZOOM, Math.max(MIN_TILE_ZOOM, Number.isFinite(raw) ? raw : MIN_TILE_ZOOM));
}

/** The tiles at zoom `z` that cover the given world-space bounds, clipped to the map. */
export function tilesCovering(projection: LocalMercator, bounds: Bounds, z: number): TileCoord[] {
  const corners = [
    [bounds.minX, bounds.minY],
    [bounds.maxX, bounds.minY],
    [bounds.minX, bounds.maxY],
    [bounds.maxX, bounds.maxY],
  ].map(([x, y]) => projection.localToTile(x, y, z));
  const n = 2 ** z;
  const xs = corners.map((c) => c.tx);
  const ys = corners.map((c) => c.ty);
  const x0 = Math.max(0, Math.floor(Math.min(...xs)));
  const x1 = Math.min(n - 1, Math.floor(Math.max(...xs)));
  const y0 = Math.max(0, Math.floor(Math.min(...ys)));
  const y1 = Math.min(n - 1, Math.floor(Math.max(...ys)));
  const tiles: TileCoord[] = [];
  for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) tiles.push({ z, x, y });
  return tiles;
}

/** The tiles that cover what a view shows, at the zoom that matches its scale. */
export function visibleTileCoords(projection: LocalMercator, view: ViewState, viewport: Viewport): TileCoord[] {
  const z = tileZoomFor(projection, view.scale);
  return tilesCovering(projection, visibleBounds(view, viewport), z);
}

/** The local-metre corner of a tile: its north-west corner and its side length. */
export function tileRect(projection: LocalMercator, tile: TileCoord): { left: number; top: number; side: number } {
  const corner = projection.tileToLocal(tile.x, tile.y, tile.z);
  return { left: corner.x, top: corner.y, side: projection.tileSize(tile.z) };
}

/**
 * The canvas matrix `[a, b, c, d, e, f]` that draws a tile image (`TILE_PIXELS` square, north at the top) at its place
 * on the screen, for a context whose transform is `pixelRatio` times the CSS pixel transform. Composed from the view's
 * matrix and the tile's own metre-to-pixel mapping, so the image rotates with the view.
 */
export function tileMatrix(projection: LocalMercator, tile: TileCoord, view: ViewState, viewport: Viewport, pixelRatio = 1): [number, number, number, number, number, number] {
  const [a, b, c, d, e, f] = worldToScreenMatrix(view, viewport);
  const { left, top, side } = tileRect(projection, tile);
  const p = side / TILE_PIXELS;
  // image (u, v) -> local (left + p*u, top - p*v) -> screen
  const m = [a * p, b * p, -c * p, -d * p, a * left + c * top + e, b * left + d * top + f];
  return m.map((value) => value * pixelRatio) as [number, number, number, number, number, number];
}

/** The screen position of a local point under a tile matrix's frame; used by specs to check the alignment. */
export function applyMatrix(m: readonly number[], u: number, v: number): Point2 {
  return { x: m[0] * u + m[2] * v + m[4], y: m[1] * u + m[3] * v + m[5] };
}
