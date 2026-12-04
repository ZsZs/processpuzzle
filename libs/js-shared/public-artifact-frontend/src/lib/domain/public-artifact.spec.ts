import { describe, expect, it } from 'vitest';
import {
  findPublicArtifact,
  parsePublicArtifactCatalog,
  PublicArtifactCatalog,
  resolvePublicArtifactUrl,
} from './public-artifact';

const catalog: PublicArtifactCatalog = {
  catalogVersion: 1,
  artifacts: [
    { id: 'designer-basics', type: 'video', title: 'Basics', version: 'v1', language: 'en', contentType: 'video/mp4', path: 'artifacts/video/designer-basics/v1/en/asset' },
    { id: 'designer-basics', type: 'video', title: 'Alapok', version: 'v2', language: 'hu', contentType: 'video/mp4', path: 'artifacts/video/designer-basics/v2/hu/asset' },
    { id: 'designer-basics', type: 'video', title: 'New basics', version: 'v3', language: 'en', contentType: 'video/mp4', path: 'artifacts/video/designer-basics/v3/en/asset' },
    { id: 'designer-basics', type: 'caption', title: 'Captions', version: 'v1', language: 'en', contentType: 'text/vtt', path: 'artifacts/caption/designer-basics/v1/en/asset' },
  ],
};

describe('parsePublicArtifactCatalog', () => {
  it('accepts multiple open-ended kinds, language variants, versions, and JSON metadata', () => {
    const parsed = parsePublicArtifactCatalog({
      catalogVersion: 1,
      artifacts: [{
        id: 'designer-basics',
        type: 'workflow-recording',
        title: 'Recording',
        version: 'v1',
        contentType: 'video/mp4',
        path: 'artifacts/workflow-recording/designer-basics/v1/und/asset',
        metadata: { transcript: 'Steps', extra: { tags: ['process', 'design'] } },
      }],
    });

    expect(parsed.artifacts[0].type).toBe('workflow-recording');
    expect(parsed.artifacts[0].metadata?.['transcript']).toBe('Steps');
  });

  it('rejects unsafe paths, malformed metadata, and duplicate identities', () => {
    expect(() => parsePublicArtifactCatalog({ ...catalog, artifacts: [{ ...catalog.artifacts[0], path: '../private/video.mp4' }] })).toThrow(/unsafe relative object path/);
    expect(() => parsePublicArtifactCatalog({ ...catalog, artifacts: [{ ...catalog.artifacts[0], metadata: ['bad'] }] })).toThrow(/metadata.*JSON object/);
    expect(() => parsePublicArtifactCatalog({ ...catalog, artifacts: [catalog.artifacts[0], catalog.artifacts[0]] })).toThrow(/duplicate artifact identity/);
  });
});

describe('resolvePublicArtifactUrl', () => {
  it('resolves bucket-relative paths under the same-origin public route', () => {
    expect(resolvePublicArtifactUrl('artifacts/video/designer-basics/v1/en/asset')).toBe('/public-artifacts/artifacts/video/designer-basics/v1/en/asset');
  });

  it.each(['../private/video.mp4', '/absolute/file', 'https://other.example/video.mp4', 'artifacts//video'])('rejects unsafe path %s', (path) => {
    expect(() => resolvePublicArtifactUrl(path)).toThrow(/unsafe relative object path/);
  });
});

describe('findPublicArtifact', () => {
  it('selects by type and id, preferring the requested language and latest version', () => {
    expect(findPublicArtifact(catalog, 'video', 'designer-basics', 'en')?.version).toBe('v3');
    expect(findPublicArtifact(catalog, 'video', 'designer-basics', 'hu')?.version).toBe('v2');
    expect(findPublicArtifact(catalog, 'caption', 'designer-basics', 'en')?.type).toBe('caption');
  });

  it('falls back to English, then an unlocalized or first available artifact', () => {
    expect(findPublicArtifact(catalog, 'video', 'designer-basics', 'de')?.version).toBe('v3');
    expect(findPublicArtifact({ catalogVersion: 1, artifacts: [{ id: 'generic', type: 'document', title: 'Guide', version: 'v1', contentType: 'text/plain', path: 'artifacts/document/generic/v1/und/asset' }] }, 'document', 'generic', 'de')?.language).toBeUndefined();
    const firstLanguage = {
      catalogVersion: 1,
      artifacts: [
        { id: 'guide', type: 'document', title: 'French', version: 'v1', language: 'fr', contentType: 'text/plain', path: 'artifacts/document/guide/v1/fr/asset' },
        { id: 'guide', type: 'document', title: 'Hungarian', version: 'v1', language: 'hu', contentType: 'text/plain', path: 'artifacts/document/guide/v1/hu/asset' },
      ],
    } satisfies PublicArtifactCatalog;
    expect(findPublicArtifact(firstLanguage, 'document', 'guide', 'de')?.language).toBe('fr');
    expect(findPublicArtifact(catalog, 'video', 'missing', 'en')).toBeUndefined();
  });
});