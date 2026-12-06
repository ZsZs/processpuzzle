import { LatLon, Point2 } from './scene.types';

const EARTH_RADIUS_M = 6_378_137;
const DEG = Math.PI / 180;

function mercatorY(latRad: number): number {
  return Math.log(Math.tan(Math.PI / 4 + latRad / 2));
}

/**
 * Web Mercator, scaled by `cos(lat₀)` and shifted to an origin, so that near the origin one unit is one metre.
 *
 * Why not a plain equirectangular projection: map tiles are Web Mercator, and with this projection a tile is an
 * axis-aligned square in the replay's frame, so tiles line up with tracks exactly. The scale error grows as
 * `cos(lat₀) / cos(lat)`: about 0.03 % at 2 km from the origin and 0.1 % at 5 km. On top of that comes the sphere
 * Web Mercator assumes, about 0.1 % off the real meridian. Right for animation and a rough distance readout, not for surveying.
 *
 * x grows to the east, y to the north.
 */
export class LocalMercator {
  private readonly k: number;
  private readonly lon0: number;
  private readonly y0: number;

  constructor(readonly origin: LatLon) {
    this.k = EARTH_RADIUS_M * Math.cos(origin.lat * DEG);
    this.lon0 = origin.lon * DEG;
    this.y0 = mercatorY(origin.lat * DEG);
  }

  project(lat: number, lon: number): Point2 {
    return { x: this.k * (lon * DEG - this.lon0), y: this.k * (mercatorY(lat * DEG) - this.y0) };
  }

  unproject(x: number, y: number): LatLon {
    const lon = (x / this.k + this.lon0) / DEG;
    const lat = (2 * Math.atan(Math.exp(y / this.k + this.y0)) - Math.PI / 2) / DEG;
    return { lat, lon };
  }

  /** The local position of a tile corner: `tx`, `ty` are tile coordinates at zoom `z` (fractions allowed). */
  tileToLocal(tx: number, ty: number, z: number): Point2 {
    const n = 2 ** z;
    const lonRad = (tx / n) * 2 * Math.PI - Math.PI;
    const mercY = Math.PI * (1 - (2 * ty) / n);
    return { x: this.k * (lonRad - this.lon0), y: this.k * (mercY - this.y0) };
  }

  /** The inverse of {@link tileToLocal}. */
  localToTile(x: number, y: number, z: number): { tx: number; ty: number } {
    const n = 2 ** z;
    const lonRad = x / this.k + this.lon0;
    const mercY = y / this.k + this.y0;
    return { tx: ((lonRad + Math.PI) / (2 * Math.PI)) * n, ty: ((1 - mercY / Math.PI) / 2) * n };
  }

  /** The side of one tile at zoom `z`, in local metres. */
  tileSize(z: number): number {
    return (this.k * 2 * Math.PI) / 2 ** z;
  }
}
