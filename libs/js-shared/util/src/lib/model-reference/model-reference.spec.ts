import { describe, expect, it } from 'vitest';
import { of, throwError } from 'rxjs';
import { modelElementId, readAllPages } from './model-reference';

describe('modelElementId', () => {
  it('joins kind and key', () => {
    expect(modelElementId('entity', 'order')).toBe('entity:order');
  });
});

describe('readAllPages', () => {
  it('follows pages until the last one', async () => {
    const pages = [
      { content: [1, 2], number: 0, totalPages: 2 },
      { content: [3], number: 1, totalPages: 2 },
    ];

    expect(await readAllPages<number>((page) => of(pages[page]))).toEqual([1, 2, 3]);
  });

  it('takes a bare array whole', async () => {
    expect(await readAllPages<number>(() => of([1, 2]))).toEqual([1, 2]);
  });

  it('wraps a lone object', async () => {
    expect(await readAllPages<object>(() => of({ a: 1 }))).toEqual([{ a: 1 }]);
  });

  it('treats a rejected read as an empty list', async () => {
    expect(await readAllPages<number>(() => throwError(() => new Error('no content')))).toEqual([]);
  });

  it('keeps what it has read when a later page fails', async () => {
    const fetchPage = (page: number) => (page === 0 ? of({ content: [1], number: 0, totalPages: 2 }) : throwError(() => new Error('boom')));

    expect(await readAllPages<number>(fetchPage)).toEqual([1]);
  });

  it('stops at the page limit', async () => {
    expect(await readAllPages<number>(() => of({ content: [1], number: 0, totalPages: 99 }), 3)).toEqual([1, 1, 1]);
  });
});
