import { sampleSeries, sourceBearing } from '../domain/series';
import { bracketIndex } from '../domain/track';
import { screenAngleDeg } from '../domain/view';
import { LatLon } from '../domain/scene.types';
import { GlyphStyle, ReplayGlyph, ReplayLayer } from './replay-layer';
import { attributionLayer, compareLayer, TileCache, tilesLayer } from './tile-layers';

const DEG = Math.PI / 180;
export const GLYPH_SIZE_PX = 14;
export const TRAIL_BANDS = 3;
const LABEL_FONT = '12px sans-serif';

/** The default actor shape: a triangle pointing along the heading. */
export const ARROW_GLYPH: ReplayGlyph = {
  id: 'arrow',
  draw(ctx, actor, style) {
    const r = style.sizePx / 2;
    ctx.beginPath();
    ctx.moveTo(0, -r);
    ctx.lineTo(r * 0.7, r);
    ctx.lineTo(0, r * 0.5);
    ctx.lineTo(-r * 0.7, r);
    ctx.closePath();
    ctx.fillStyle = style.color;
    ctx.fill();
    ctx.lineWidth = 1;
    ctx.strokeStyle = '#ffffff';
    ctx.stroke();
  },
};

export const DOT_GLYPH: ReplayGlyph = {
  id: 'dot',
  draw(ctx, actor, style) {
    ctx.beginPath();
    ctx.arc(0, 0, style.sizePx / 3, 0, 2 * Math.PI);
    ctx.fillStyle = style.color;
    ctx.fill();
    ctx.lineWidth = 1;
    ctx.strokeStyle = '#ffffff';
    ctx.stroke();
  },
};

export const BUILTIN_GLYPHS: readonly ReplayGlyph[] = [ARROW_GLYPH, DOT_GLYPH];

export const FEATURES_LAYER_ID = 'features';
export const TRAILS_LAYER_ID = 'trails';
export const ACTORS_LAYER_ID = 'actors';
export const LABELS_LAYER_ID = 'labels';
export const DIRECTION_LAYER_ID = 'direction';

/** Points, lines and polygons; one that is not valid at the current time is left out. */
export function featuresLayer(): ReplayLayer {
  return {
    id: FEATURES_LAYER_ID,
    order: 10,
    draw(ctx, frame) {
      ctx.font = LABEL_FONT;
      for (const feature of frame.scene.features) {
        if ((feature.validFrom !== undefined && frame.time < feature.validFrom) || (feature.validTo !== undefined && frame.time > feature.validTo)) continue;
        const pts = feature.points.map((p) => frame.toScreen(p.x, p.y));
        ctx.strokeStyle = feature.color;
        ctx.fillStyle = feature.color;
        ctx.lineWidth = 2;
        if (feature.kind === 'point') {
          ctx.beginPath();
          ctx.arc(pts[0].x, pts[0].y, 5, 0, 2 * Math.PI);
          ctx.fill();
        } else {
          ctx.beginPath();
          pts.forEach((p, i) => (i === 0 ? ctx.moveTo(p.x, p.y) : ctx.lineTo(p.x, p.y)));
          if (feature.kind === 'polygon') {
            ctx.closePath();
            ctx.globalAlpha = 0.15;
            ctx.fill();
            ctx.globalAlpha = 1;
          }
          ctx.stroke();
        }
        if (feature.label) {
          ctx.fillStyle = feature.color;
          ctx.fillText(feature.label, pts[0].x + 8, pts[0].y - 8);
        }
      }
    },
  };
}

/**
 * The recent past of each actor, in {@link TRAIL_BANDS} bands that grow more opaque towards the actor. One path per
 * band, not per segment, so the number of canvas state changes does not grow with the trail length.
 */
export function trailsLayer(): ReplayLayer {
  return {
    id: TRAILS_LAYER_ID,
    order: 20,
    draw(ctx, frame) {
      if (frame.trailMs <= 0) return;
      ctx.lineWidth = 2;
      ctx.lineJoin = 'round';
      frame.scene.actors.forEach((actor, k) => {
        const sample = frame.samples[k];
        if (!sample.present) return;
        const { t, x, y } = actor.track;
        const last = bracketIndex(t, frame.time);
        const from = frame.time - frame.trailMs;
        let first = last;
        while (first > 0 && t[first - 1] >= from) first--;
        // The trail is the retained samples plus the interpolated current position at its end.
        const count = last - first + 2;
        if (count < 2) return;
        const pointAt = (n: number) => (n === count - 1 ? frame.toScreen(sample.x, sample.y) : frame.toScreen(x[first + n], y[first + n]));
        ctx.strokeStyle = actor.color;
        for (let band = 0; band < TRAIL_BANDS; band++) {
          const lo = Math.floor(((count - 1) * band) / TRAIL_BANDS);
          const hi = Math.floor(((count - 1) * (band + 1)) / TRAIL_BANDS);
          if (hi <= lo) continue;
          ctx.globalAlpha = (band + 1) / (TRAIL_BANDS + 1);
          ctx.beginPath();
          const start = pointAt(lo);
          ctx.moveTo(start.x, start.y);
          for (let n = lo + 1; n <= hi; n++) {
            const p = pointAt(n);
            ctx.lineTo(p.x, p.y);
          }
          ctx.stroke();
        }
        ctx.globalAlpha = 1;
      });
    },
  };
}

/** Every present actor through its glyph, rotated to its heading; a selected or highlighted one gets a ring. */
export function actorsLayer(glyphs: ReadonlyMap<string, ReplayGlyph>): ReplayLayer {
  return {
    id: ACTORS_LAYER_ID,
    order: 40,
    draw(ctx, frame) {
      frame.scene.actors.forEach((actor, k) => {
        const sample = frame.samples[k];
        if (!sample.present) return;
        const p = frame.toScreen(sample.x, sample.y);
        const selected = actor.id === frame.selectedId;
        const highlighted = frame.highlightIds.has(actor.id);
        const style: GlyphStyle = { color: actor.color, sizePx: GLYPH_SIZE_PX, selected, highlighted, stale: sample.stale };
        if (selected || highlighted) {
          ctx.beginPath();
          ctx.arc(p.x, p.y, GLYPH_SIZE_PX, 0, 2 * Math.PI);
          ctx.lineWidth = selected ? 3 : 2;
          ctx.strokeStyle = selected ? '#000000' : '#ffb300';
          ctx.stroke();
        }
        ctx.save();
        ctx.translate(p.x, p.y);
        ctx.rotate(screenAngleDeg(frame.view, sample.heading) * DEG);
        if (sample.stale) ctx.globalAlpha = 0.45;
        (glyphs.get(actor.glyph) ?? ARROW_GLYPH).draw(ctx, actor, style);
        ctx.restore();
      });
    },
  };
}

/** Names next to the actors, on a light backing so they read over tiles. */
export function labelsLayer(): ReplayLayer {
  return {
    id: LABELS_LAYER_ID,
    order: 50,
    draw(ctx, frame) {
      ctx.font = LABEL_FONT;
      ctx.textBaseline = 'middle';
      frame.scene.actors.forEach((actor, k) => {
        const sample = frame.samples[k];
        if (!sample.present) return;
        const p = frame.toScreen(sample.x, sample.y);
        const x = p.x + GLYPH_SIZE_PX;
        const width = ctx.measureText(actor.label).width;
        ctx.fillStyle = 'rgba(255, 255, 255, 0.75)';
        ctx.fillRect(x - 2, p.y - 8, width + 4, 16);
        ctx.fillStyle = '#212121';
        ctx.fillText(actor.label, x, p.y);
      });
    },
  };
}

/** An arrow in the top-right corner for the first series (or the named one): where its quantity is heading now. */
export function directionLayer(): ReplayLayer {
  return {
    id: DIRECTION_LAYER_ID,
    order: 60,
    draw(ctx, frame) {
      const series = frame.scene.series.find((s) => s.id === frame.directionSeriesId) ?? frame.scene.series[0];
      if (!series) return;
      const value = sampleSeries(series, frame.time);
      const heading = (sourceBearing(series, value.direction) + 180) % 360;
      const cx = frame.viewport.width - 40;
      const cy = 44;
      ctx.save();
      ctx.fillStyle = 'rgba(255, 255, 255, 0.8)';
      ctx.beginPath();
      ctx.arc(cx, cy, 30, 0, 2 * Math.PI);
      ctx.fill();
      ctx.translate(cx, cy);
      ctx.rotate(screenAngleDeg(frame.view, heading) * DEG);
      ctx.beginPath();
      ctx.moveTo(0, 20);
      ctx.lineTo(0, -12);
      ctx.moveTo(-7, -4);
      ctx.lineTo(0, -14);
      ctx.lineTo(7, -4);
      ctx.lineWidth = 3;
      ctx.strokeStyle = '#0d47a1';
      ctx.stroke();
      ctx.restore();
      ctx.font = LABEL_FONT;
      ctx.textAlign = 'center';
      ctx.fillStyle = '#212121';
      const magnitude = Number.isFinite(value.magnitude) ? ` ${value.magnitude.toFixed(1)}` : '';
      ctx.fillText(`${Math.round(sourceBearing(series, value.direction))}°${magnitude}`, cx, cy + 44);
      ctx.textAlign = 'start';
    },
  };
}

/** A map background: the tile template, what the provider requires shown, the scene's origin and the image cache. */
export interface TileBackground {
  readonly urlTemplate: string;
  readonly attribution: string;
  readonly origin: LatLon;
  readonly cache: TileCache;
}

/** The built-in layers; the map tiles and their attribution only when there is a background to draw. */
export function builtinLayers(glyphs: ReadonlyMap<string, ReplayGlyph>, background?: TileBackground): ReplayLayer[] {
  const layers = [featuresLayer(), trailsLayer(), compareLayer(), actorsLayer(glyphs), labelsLayer(), directionLayer()];
  if (!background) return layers;
  return [tilesLayer(background.urlTemplate, background.origin, background.cache), attributionLayer(background.attribution), ...layers];
}
