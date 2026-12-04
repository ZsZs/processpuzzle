export const PUBLIC_ARTIFACT_CATALOG_VERSION = 1;
export const PUBLIC_ARTIFACT_CATALOG_PATH = '/public-artifacts/catalog.json';
export const PUBLIC_ARTIFACT_BASE_PATH = '/public-artifacts/';

const IDENTIFIER = /^[a-z0-9](?:[a-z0-9._-]*[a-z0-9])?$/;
const LANGUAGE = /^[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*$/;
const VERSION = /^[A-Za-z0-9][A-Za-z0-9._+-]*$/;
const OBJECT_PATH_SEGMENT = /^[A-Za-z0-9_-][A-Za-z0-9._-]*$/;
const MIME_TYPE = /^[A-Za-z0-9!#$&^_.+-]+\/[A-Za-z0-9!#$&^_.+-]+$/;

export type JsonValue = null | boolean | number | string | JsonValue[] | { [key: string]: JsonValue };

/** A public artifact record; `type` and `metadata` remain open to future artifact kinds. */
export interface PublicArtifact {
  readonly id: string;
  readonly type: string;
  readonly title: string;
  readonly description?: string;
  readonly version: string;
  readonly language?: string;
  readonly contentType: string;
  readonly path: string;
  readonly metadata?: Readonly<Record<string, JsonValue>>;
}

export interface PublicArtifactCatalog {
  readonly catalogVersion: number;
  readonly publishedAt?: string;
  readonly artifacts: readonly PublicArtifact[];
}

export const EMPTY_PUBLIC_ARTIFACT_CATALOG: PublicArtifactCatalog = {
  catalogVersion: PUBLIC_ARTIFACT_CATALOG_VERSION,
  artifacts: [],
};

export class PublicArtifactCatalogError extends Error {}

type RecordValue = Record<string, unknown>;

function isRecord(value: unknown): value is RecordValue {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isJsonValue(value: unknown): value is JsonValue {
  if (value === null || typeof value === 'string' || typeof value === 'boolean') return true;
  if (typeof value === 'number') return Number.isFinite(value);
  if (Array.isArray(value)) return value.every(isJsonValue);
  return isRecord(value) && Object.values(value).every(isJsonValue);
}

function isSafeObjectPath(path: unknown): path is string {
  return typeof path === 'string' && path.split('/').every((segment) => OBJECT_PATH_SEGMENT.test(segment));
}

function validateAllowedArtifactFields(value: RecordValue, where: string): void {
  const allowedFields = new Set(['id', 'type', 'title', 'description', 'version', 'language', 'contentType', 'path', 'metadata']);
  for (const field of Object.keys(value)) {
    if (!allowedFields.has(field)) throw new PublicArtifactCatalogError(`${where}: unsupported field '${field}'`);
  }
}

function validateRequiredArtifactFields(value: RecordValue, where: string): void {
  for (const field of ['id', 'type', 'title', 'version', 'contentType', 'path']) {
    if (typeof value[field] !== 'string' || value[field].trim() === '') {
      throw new PublicArtifactCatalogError(`${where}: '${field}' is required`);
    }
  }
}

function validateArtifactIdentity(value: RecordValue, where: string): void {
  if (!IDENTIFIER.test(value['id'] as string)) throw new PublicArtifactCatalogError(`${where}: 'id' must be a lowercase safe identifier`);
  if (!IDENTIFIER.test(value['type'] as string)) throw new PublicArtifactCatalogError(`${where}: 'type' must be a lowercase safe identifier`);
  if (!VERSION.test(value['version'] as string)) throw new PublicArtifactCatalogError(`${where}: 'version' must be a safe path segment`);
  if (!MIME_TYPE.test(value['contentType'] as string)) throw new PublicArtifactCatalogError(`${where}: 'contentType' must be a MIME type`);
  if (!isSafeObjectPath(value['path'])) throw new PublicArtifactCatalogError(`${where}: unsafe relative object path`);
}

function validateOptionalArtifactFields(value: RecordValue, where: string): void {
  if (value['description'] !== undefined && typeof value['description'] !== 'string') {
    throw new PublicArtifactCatalogError(`${where}: 'description' must be a string`);
  }
  if (value['language'] !== undefined && (typeof value['language'] !== 'string' || !LANGUAGE.test(value['language']))) {
    throw new PublicArtifactCatalogError(`${where}: 'language' must be a BCP 47 language tag`);
  }
  if (value['metadata'] !== undefined && (!isRecord(value['metadata']) || !isJsonValue(value['metadata']))) {
    throw new PublicArtifactCatalogError(`${where}: 'metadata' must be a JSON object`);
  }
}

function validateArtifact(value: unknown, where: string): PublicArtifact {
  if (!isRecord(value)) throw new PublicArtifactCatalogError(`${where}: artifact must be an object`);
  validateAllowedArtifactFields(value, where);
  validateRequiredArtifactFields(value, where);
  validateArtifactIdentity(value, where);
  validateOptionalArtifactFields(value, where);

  return {
    id: value['id'] as string,
    type: value['type'] as string,
    title: value['title'] as string,
    ...(value['description'] === undefined ? {} : { description: value['description'] as string }),
    version: value['version'] as string,
    ...(value['language'] === undefined ? {} : { language: value['language'] as string }),
    contentType: value['contentType'] as string,
    path: value['path'] as string,
    ...(value['metadata'] === undefined ? {} : { metadata: value['metadata'] as Record<string, JsonValue> }),
  };
}

/** Parses the JSON response and rejects duplicate identities, malformed metadata, and unsafe paths. */
export function parsePublicArtifactCatalog(value: unknown): PublicArtifactCatalog {
  if (!isRecord(value) || value['catalogVersion'] !== PUBLIC_ARTIFACT_CATALOG_VERSION || !Array.isArray(value['artifacts'])) {
    throw new PublicArtifactCatalogError(`catalog must use catalogVersion ${PUBLIC_ARTIFACT_CATALOG_VERSION} and contain an artifacts array`);
  }
  for (const field of Object.keys(value)) {
    if (!['catalogVersion', 'publishedAt', 'artifacts'].includes(field)) {
      throw new PublicArtifactCatalogError(`catalog: unsupported field '${field}'`);
    }
  }
  if (value['publishedAt'] !== undefined && (typeof value['publishedAt'] !== 'string' || Number.isNaN(Date.parse(value['publishedAt'] as string)))) {
    throw new PublicArtifactCatalogError(`catalog: 'publishedAt' must be a date-time string`);
  }

  const identities = new Set<string>();
  const paths = new Set<string>();
  const artifacts = (value['artifacts'] as unknown[]).map((entry, index) => {
    const artifact = validateArtifact(entry, `catalog.artifacts[${index}]`);
    const identity = JSON.stringify([artifact.type, artifact.id, artifact.version, artifact.language ?? null]);
    if (identities.has(identity)) throw new PublicArtifactCatalogError(`catalog: duplicate artifact identity '${artifact.type}/${artifact.id}'`);
    if (paths.has(artifact.path)) throw new PublicArtifactCatalogError(`catalog: duplicate object path '${artifact.path}'`);
    identities.add(identity);
    paths.add(artifact.path);
    return artifact;
  });

  return {
    catalogVersion: PUBLIC_ARTIFACT_CATALOG_VERSION,
    ...(value['publishedAt'] === undefined ? {} : { publishedAt: value['publishedAt'] as string }),
    artifacts,
  };
}

/** Resolves a validated bucket-relative key under the stable same-origin read path. */
export function resolvePublicArtifactUrl(path: string): string {
  if (!isSafeObjectPath(path)) throw new PublicArtifactCatalogError('unsafe relative object path');
  return `${PUBLIC_ARTIFACT_BASE_PATH}${path.split('/').map(encodeURIComponent).join('/')}`;
}

/** Selects the latest matching version: requested language, English, unlocalized, then first available language. */
export function findPublicArtifact(
  catalog: PublicArtifactCatalog,
  type: string,
  id: string,
  language: string,
  fallbackLanguage = 'en',
): PublicArtifact | undefined {
  const candidates = catalog.artifacts.filter((artifact) => artifact.type === type && artifact.id === id);
  const latest = (matches: (artifact: PublicArtifact) => boolean) => {
    for (let index = candidates.length - 1; index >= 0; index--) {
      if (matches(candidates[index])) return candidates[index];
    }
    return undefined;
  };

  return latest((artifact) => artifact.language === language)
    ?? latest((artifact) => artifact.language === fallbackLanguage)
    ?? latest((artifact) => artifact.language === undefined)
    ?? candidates[0];
}