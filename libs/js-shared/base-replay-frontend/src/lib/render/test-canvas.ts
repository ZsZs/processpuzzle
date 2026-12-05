/**
 * A 2D context that records every call and ignores property writes, for specs that draw. Named `test-` so the
 * library build leaves it out.
 */
export function fakeContext() {
  const calls: { name: string; args: unknown[] }[] = [];
  const target: Record<string, unknown> = {};
  const ctx = new Proxy(target, {
    get(_t, name: string) {
      if (name === 'measureText') return (text: string) => ({ width: text.length * 6 });
      return (...args: unknown[]) => calls.push({ name, args });
    },
    set: () => true,
  }) as unknown as CanvasRenderingContext2D;
  return { ctx, calls, count: (name: string) => calls.filter((c) => c.name === name).length };
}
