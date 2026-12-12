import { TestBed } from '@angular/core/testing';
import { afterEach, describe, expect, it } from 'vitest';
import { LocalStorageModelMapLayoutStore, MODEL_MAP_LAYOUT_STORE } from './model-map-layout.store';

describe('LocalStorageModelMapLayoutStore', () => {
  const store = new LocalStorageModelMapLayoutStore();

  afterEach(() => localStorage.clear());

  it('is what the token provides by default', () => {
    expect(TestBed.inject(MODEL_MAP_LAYOUT_STORE)).toBeInstanceOf(LocalStorageModelMapLayoutStore);
  });

  it('loads nothing before anything was saved', async () => {
    expect(await store.load('all')).toEqual({});
  });

  it('round-trips an arrangement per view', async () => {
    await store.save('all', { a: { x: 1, y: 2 } });
    await store.save('other', { b: { x: 3, y: 4 } });

    expect(await store.load('all')).toEqual({ a: { x: 1, y: 2 } });
    expect(await store.load('other')).toEqual({ b: { x: 3, y: 4 } });
  });

  it('forgets a cleared view', async () => {
    await store.save('all', { a: { x: 1, y: 2 } });
    await store.clear('all');

    expect(await store.load('all')).toEqual({});
  });

  it('treats unreadable storage as never saved', async () => {
    localStorage.setItem('pp.model-map.layout.all', '{not json');

    expect(await store.load('all')).toEqual({});
  });
});
