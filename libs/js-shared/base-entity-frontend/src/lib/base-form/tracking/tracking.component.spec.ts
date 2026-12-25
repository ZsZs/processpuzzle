import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FormControlType } from '../../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../../base-entity/base-entity-attr.descriptor';
import { BaseEntityStoreApi } from '../../base-entity-store/base-entity.store';
import { TestEntity } from '../../test-entity';
import { setupFormControlTest } from '../../../test-setup';
import { TRACK_FIX_SOURCE, TRACK_POINT_SINK, TrackFixSource, TrackPointSink } from './track-point-sink';
import { TrackFix } from './track-position-buffer';
import { TrackingComponent } from './tracking.component';

const fix = (n: number): TrackFix => ({ capturedAt: new Date(n * 1000).toISOString(), latitude: 47.5, longitude: 19.04 + n / 1e5 });

async function setupTracking(options: { id?: string; sendFails?: number; refuse?: boolean } = {}) {
  let onFix: ((fix: TrackFix) => void) | undefined;
  const stop = vi.fn();
  const fixSource: TrackFixSource = {
    isAvailable: () => true,
    watch: vi.fn((next: (fix: TrackFix) => void) => {
      onFix = next;
      return stop;
    }),
  };
  let failures = options.sendFails ?? 0;
  const sink: TrackPointSink = {
    send: vi.fn(async () => {
      if (failures-- > 0) throw new Error('offline');
    }),
  };
  const config = new BaseEntityAttrDescriptor('tracking', FormControlType.TRACKING, 'Tracking');
  // TestEntity replaces an empty id with a generated one, so the id is set after construction.
  const entity = new TestEntity('1', 'name');
  entity.id = options.id ?? '1';
  const harness = await setupFormControlTest(TrackingComponent, config, entity, [
    { provide: TRACK_FIX_SOURCE, useValue: fixSource },
    { provide: TRACK_POINT_SINK, useValue: sink },
  ]);
  const component = harness.component as TrackingComponent<TestEntity>;
  const store = {
    add: vi.fn(async (values: TestEntity) => (options.refuse ? undefined : { ...values, id: 'created', version: 0 })),
    update: vi.fn(async (values: TestEntity) => values),
  };
  component.store = store as unknown as BaseEntityStoreApi<TestEntity>;
  return { component, sink, store, stop, fixSource, emit: (value: TrackFix) => onFix?.(value) };
}

describe('TrackingComponent', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('starts capturing when switched on and sends the held fixes on the next interval', async () => {
    const { component, sink, fixSource, emit } = await setupTracking();

    await component.toggle(true);
    emit(fix(1));
    emit(fix(2));
    await vi.advanceTimersByTimeAsync(10_000);

    expect(fixSource.watch).toHaveBeenCalledTimes(1);
    expect(sink.send).toHaveBeenCalledWith('1', [fix(1), fix(2)]);
    expect(component.sent()).toBe(2);
    expect(component.on()).toBe(true);
  });

  it('sends what it still holds and stops capturing when switched off', async () => {
    const { component, sink, stop, emit } = await setupTracking();
    await component.toggle(true);
    emit(fix(1));

    await component.toggle(false);

    expect(stop).toHaveBeenCalledTimes(1);
    expect(sink.send).toHaveBeenCalledWith('1', [fix(1)]);
    expect(component.on()).toBe(false);
  });

  it('keeps the fixes of a failed send for the next attempt', async () => {
    const { component, sink, emit } = await setupTracking({ sendFails: 1 });
    await component.toggle(true);
    emit(fix(1));

    await vi.advanceTimersByTimeAsync(10_000);
    expect(component.failed()).toBe(true);
    expect(component.sent()).toBe(0);
    await vi.advanceTimersByTimeAsync(10_000);

    expect(sink.send).toHaveBeenLastCalledWith('1', [fix(1)]);
    expect(component.sent()).toBe(1);
    expect(component.failed()).toBe(false);
  });

  it('opens the saved record when first switched on, without marking the form dirty', async () => {
    const { component, store, fixSource } = await setupTracking({ id: '' });
    const navigator = { navigateToDetails: vi.fn(async () => true) };
    Reflect.set(component, 'formNavigator', navigator);
    const control = component.formGroup.get('tracking');

    await component.toggle(true);

    expect(store.add).toHaveBeenCalledWith(expect.objectContaining({ tracking: true }));
    expect(navigator.navigateToDetails).toHaveBeenCalledWith(expect.any(String), 'created');
    expect(fixSource.watch).not.toHaveBeenCalled();
    expect(control?.pristine).toBe(true);
  });

  it('stores the switch off once the held fixes are sent', async () => {
    const { component, store, sink, emit } = await setupTracking();
    await component.toggle(true);
    emit(fix(1));

    await component.toggle(false);

    expect(sink.send).toHaveBeenCalledWith('1', [fix(1)]);
    expect(store.update).toHaveBeenCalledWith(expect.objectContaining({ id: '1', tracking: false }));
  });

  it('does not start capturing when the server does not create the record', async () => {
    const { component, fixSource } = await setupTracking({ id: '', refuse: true });

    await component.toggle(true);

    expect(fixSource.watch).not.toHaveBeenCalled();
    expect(component.on()).toBe(false);
  });
});
