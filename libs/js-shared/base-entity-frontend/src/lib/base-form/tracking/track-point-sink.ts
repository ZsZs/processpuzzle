import { inject, Injectable, InjectionToken } from '@angular/core';
import { TrackFix } from './track-position-buffer';

/** Where a tracking control gets the device's positions from. The default asks the browser; a host may replace it. */
export interface TrackFixSource {
  isAvailable(): boolean;
  /** Starts reporting positions; returns the function that stops them. */
  watch(onFix: (fix: TrackFix) => void, onError: () => void): () => void;
}

/** Where a tracking control sends its batches: the record's track on the server. Provided by the application. */
export interface TrackPointSink {
  /** Resolves once the server has stored the fixes; rejects when it has not, and the fixes are kept for a retry. */
  send(recordId: string, fixes: readonly TrackFix[]): Promise<void>;
}

export const TRACK_POINT_SINK = new InjectionToken<TrackPointSink>('TRACK_POINT_SINK');

@Injectable({ providedIn: 'root' })
export class BrowserTrackFixSource implements TrackFixSource {
  isAvailable(): boolean {
    return globalThis.isSecureContext !== false && !!globalThis.navigator?.geolocation;
  }

  watch(onFix: (fix: TrackFix) => void, onError: () => void): () => void {
    const id = globalThis.navigator.geolocation.watchPosition(
      (position) =>
        onFix({
          capturedAt: new Date(position.timestamp).toISOString(),
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
          accuracy: position.coords.accuracy,
          speed: position.coords.speed ?? undefined,
          heading: position.coords.heading ?? undefined,
        }),
      () => onError(),
      { enableHighAccuracy: true, maximumAge: 0, timeout: 20000 },
    );
    return () => globalThis.navigator.geolocation.clearWatch(id);
  }
}

export const TRACK_FIX_SOURCE = new InjectionToken<TrackFixSource>('TRACK_FIX_SOURCE', {
  providedIn: 'root',
  factory: () => inject(BrowserTrackFixSource),
});
