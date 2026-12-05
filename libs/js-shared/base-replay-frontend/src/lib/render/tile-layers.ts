import { LocalMercator } from '../domain/local-mercator';
import { LatLon } from '../domain/scene.types';
import { tileMatrix, visibleTileCoords, TILE_PIXELS } from '../domain/tile-math';
import { ViewState } from '../domain/view';
import { ReplayFrame, ReplayLayer } from './replay-layer';

export const TILES_LAYER_ID = 'tiles';
export const ATTRIBUTION_LAYER_ID = 'attribution';
export const COMPARE_LAYER_ID = 'compare';
export const TILE_CACHE_LIMIT = 256;

type Entry = { image: HTMLImageElement; ready: boolean };

/**
 * Tile images, least recently used first out. A tile is requested once; a tile that fails stays failed, so a missing
 * server is not asked again on every frame. `onReady` runs when a tile arrives, to redraw a paused replay.
 */
export class TileCache {
  private readonly entries = new Map<string, Entry>();

  constructor(
    private readonly onReady: () => void,
    private readonly createImage: () => HTMLImageElement = () => new Image(),
    private readonly limit = TILE_CACHE_LIMIT,
  ) {}

  /** The loaded image for a URL, or undefined while it loads, failed, or was never asked for (which starts the load). */
  ready(url: string): HTMLImageElement | undefined {
    const entry = this.entries.get(url);
    if (!entry) {
      this.start(url);
      return undefined;
    }
    // Re-insert to mark it most recently used.
    this.entries.delete(url);
    this.entries.set(url, entry);
    return entry.ready ? entry.image : undefined;
  }

  get size(): number {
    return this.entries.size;
  }

  private start(url: string): void {
    const image = this.createImage();
    const entry: Entry = { image, ready: false };
    image.crossOrigin = 'anonymous';
    image.onload = () => {
      entry.ready = true;
      this.onReady();
    };
    // A failed tile keeps its entry, not ready, so it is not requested again until it is evicted.
    image.onerror = () => undefined;
    this.entries.set(url, entry);
    while (this.entries.size > this.limit) {
      const oldest = this.entries.keys().next().value;
      if (oldest === undefined) break;
      this.entries.delete(oldest);
    }
    image.src = url;
  }
}

/** The URL of one tile from a template with `{z}`, `{x}` and `{y}`. */
export function tileUrl(template: string, z: number, x: number, y: number): string {
  return template.replaceAll('{z}', String(z)).replaceAll('{x}', String(x)).replaceAll('{y}', String(y));
}

/**
 * Map tiles under the scene, drawn at the zoom that matches the view and rotated with it. A tile still loading leaves
 * its place empty rather than drawing a stand-in, so a slow server shows the background, not a blurred guess.
 */
export function tilesLayer(urlTemplate: string, origin: LatLon, cache: TileCache): ReplayLayer {
  const projection = new LocalMercator(origin);
  return {
    id: TILES_LAYER_ID,
    order: 0,
    draw(ctx, frame) {
      const view: ViewState = frame.view;
      for (const tile of visibleTileCoords(projection, view, frame.viewport)) {
        const image = cache.ready(tileUrl(urlTemplate, tile.z, tile.x, tile.y));
        if (!image) continue;
        const [a, b, c, d, e, f] = tileMatrix(projection, tile, view, frame.viewport, frame.pixelRatio);
        ctx.setTransform(a, b, c, d, e, f);
        ctx.drawImage(image, 0, 0, TILE_PIXELS, TILE_PIXELS);
      }
    },
  };
}

/** The attribution a tile provider requires, always visible in the bottom-right corner, above the other layers. */
export function attributionLayer(text: string): ReplayLayer {
  return {
    id: ATTRIBUTION_LAYER_ID,
    order: 70,
    draw(ctx, frame) {
      ctx.font = '11px sans-serif';
      const width = ctx.measureText(text).width;
      const x = frame.viewport.width - width - 8;
      const y = frame.viewport.height - 6;
      ctx.fillStyle = 'rgba(255, 255, 255, 0.8)';
      ctx.fillRect(x - 4, y - 12, width + 8, 15);
      ctx.fillStyle = '#212121';
      ctx.textBaseline = 'alphabetic';
      ctx.fillText(text, x, y);
    },
  };
}

/**
 * A line between the selected actor and the one compared with it, drawn over the actors. Nothing is drawn unless both
 * are on the scene at this time.
 */
export function compareLayer(): ReplayLayer {
  return {
    id: COMPARE_LAYER_ID,
    order: 30,
    draw(ctx, frame: ReplayFrame) {
      if (!frame.selectedId || !frame.compareId) return;
      const ia = frame.scene.actors.findIndex((actor) => actor.id === frame.selectedId);
      const ib = frame.scene.actors.findIndex((actor) => actor.id === frame.compareId);
      if (ia < 0 || ib < 0) return;
      const sa = frame.samples[ia];
      const sb = frame.samples[ib];
      if (!sa.present || !sb.present) return;
      const pa = frame.toScreen(sa.x, sa.y);
      const pb = frame.toScreen(sb.x, sb.y);
      ctx.beginPath();
      ctx.setLineDash([6, 4]);
      ctx.moveTo(pa.x, pa.y);
      ctx.lineTo(pb.x, pb.y);
      ctx.lineWidth = 2;
      ctx.strokeStyle = '#212121';
      ctx.stroke();
      ctx.setLineDash([]);
      ctx.beginPath();
      ctx.arc(pb.x, pb.y, 9, 0, 2 * Math.PI);
      ctx.lineWidth = 2;
      ctx.strokeStyle = '#212121';
      ctx.stroke();
    },
  };
}
