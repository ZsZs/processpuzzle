import { describe, expect, it } from 'vitest';
import { contextObjectsOf } from './app-route-builder';

describe('contextObjectsOf', () => {
  it('names the context each placeholder parameter stands for', () => {
    expect(contextObjectsOf(['race', 'unknown', 'lap', 'unknown', 'analyse'], 'race/unknown/lap/unknown/analyse')).toEqual({
      contextObject1: 'race',
      contextObject3: 'lap',
    });
  });

  it('names nothing for a route without placeholders', () => {
    expect(contextObjectsOf(['race', 'chat'], 'race/chat')).toEqual({});
  });

  it('names nothing for a placeholder with no context before it', () => {
    expect(contextObjectsOf(['unknown', 'chat'], 'unknown/chat')).toEqual({});
  });
});
