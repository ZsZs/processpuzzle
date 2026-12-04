#!/usr/bin/env node
import { createHash, createHmac } from 'node:crypto';

export const PUBLIC_ARTIFACTS_BUCKET = 'processpuzzle-public-artifacts';
export const CATALOG_VERSION = 1;

const IDENTIFIER = /^[a-z0-9](?:[a-z0-9._-]*[a-z0-9])?$/;
const LANGUAGE = /^[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*$/;
const VERSION = /^[A-Za-z0-9][A-Za-z0-9._+-]*$/;
const SAFE_PATH = /^[A-Za-z0-9_-][A-Za-z0-9._-]*(\/[A-Za-z0-9_-][A-Za-z0-9._-]*)*$/;
const MIME_TYPE = /^[A-Za-z0-9!#$&^_.+-]+\/[A-Za-z0-9!#$&^_.+-]+$/;
const EMPTY_SHA256 = createHash('sha256').update('').digest('hex');

/** @typedef {null | boolean | number | string | JsonValue[] | { [key: string]: JsonValue }} JsonValue */
/** @typedef {{ id: string, type: string, title: string, description?: string, version: string, language?: string, contentType: string, path: string, metadata?: { [key: string]: JsonValue } }} PublicArtifact */
/** @typedef {{ catalogVersion: number, publishedAt?: string, artifacts: PublicArtifact[] }} PublicArtifactCatalog */
/** @typedef {{ id: string, type: string, title: string, description?: string, language?: string, contentType: string, metadata?: { [key: string]: JsonValue }, content: Uint8Array }} PublicArtifactSource */

export class PublicArtifactError extends Error {}

const isRecord = (value) =>
  value !== null &&
  typeof value === 'object' &&
  !Array.isArray(value) &&
  (Object.getPrototypeOf(value) === Object.prototype || Object.getPrototypeOf(value) === null);

function isJsonValue(value) {
  if (value === null || typeof value === 'string' || typeof value === 'boolean') return true;
  if (typeof value === 'number') return Number.isFinite(value);
  if (Array.isArray(value)) return value.every(isJsonValue);
  return isRecord(value) && Object.values(value).every(isJsonValue);
}

function canonicalJson(value) {
  if (Array.isArray(value)) return `[${value.map(canonicalJson).join(',')}]`;
  if (isRecord(value)) {
    return `{${Object.keys(value)
      .sort()
      .map((key) => `${JSON.stringify(key)}:${canonicalJson(value[key])}`)
      .join(',')}}`;
  }
  return JSON.stringify(value);
}

function sha256(bytes) {
  return createHash('sha256').update(bytes).digest('hex');
}

function identityOf(artifact) {
  return JSON.stringify([artifact.type, artifact.id, artifact.version, artifact.language ?? null]);
}

function validateMetadata(metadata, where) {
  if (metadata === undefined) return;
  if (!isRecord(metadata) || !isJsonValue(metadata)) {
    throw new PublicArtifactError(`${where}: metadata must be a JSON object`);
  }
}

function safePath(path, where) {
  if (typeof path !== 'string' || !SAFE_PATH.test(path) || path.split('/').some((segment) => segment === '.' || segment === '..')) {
    throw new PublicArtifactError(`${where}: unsafe relative object path`);
  }
}

function validateAllowedArtifactFields(artifact, where) {
  const allowed = new Set(['id', 'type', 'title', 'description', 'version', 'language', 'contentType', 'path', 'metadata']);
  for (const field of Object.keys(artifact)) {
    if (!allowed.has(field)) throw new PublicArtifactError(`${where}: unsupported field '${field}'`);
  }
}

function validateRequiredArtifactFields(artifact, where) {
  for (const field of ['id', 'type', 'title', 'version', 'contentType', 'path']) {
    if (typeof artifact[field] !== 'string' || artifact[field].trim() === '') {
      throw new PublicArtifactError(`${where}: '${field}' is required`);
    }
  }
}

function validateArtifactIdentity(artifact, where) {
  if (!IDENTIFIER.test(artifact.id)) throw new PublicArtifactError(`${where}: 'id' must be a lowercase safe identifier`);
  if (!IDENTIFIER.test(artifact.type)) throw new PublicArtifactError(`${where}: 'type' must be a lowercase safe identifier`);
  if (!VERSION.test(artifact.version) || artifact.version === '.' || artifact.version === '..') {
    throw new PublicArtifactError(`${where}: 'version' must be a safe path segment`);
  }
  if (!MIME_TYPE.test(artifact.contentType)) throw new PublicArtifactError(`${where}: 'contentType' must be a MIME type`);
}

function validateOptionalArtifactFields(artifact, where) {
  if (artifact.description !== undefined && typeof artifact.description !== 'string') {
    throw new PublicArtifactError(`${where}: 'description' must be a string`);
  }
  if (artifact.language !== undefined && (typeof artifact.language !== 'string' || !LANGUAGE.test(artifact.language))) {
    throw new PublicArtifactError(`${where}: 'language' must be a BCP 47 language tag`);
  }
  validateMetadata(artifact.metadata, where);
}

function validateArtifact(artifact, where) {
  if (!isRecord(artifact)) throw new PublicArtifactError(`${where}: artifact must be an object`);
  validateAllowedArtifactFields(artifact, where);
  validateRequiredArtifactFields(artifact, where);
  validateArtifactIdentity(artifact, where);
  validateOptionalArtifactFields(artifact, where);
  safePath(artifact.path, where);
  const expectedPath = `artifacts/${artifact.type}/${artifact.id}/${artifact.version}/${artifact.language ?? 'und'}/asset`;
  if (artifact.path !== expectedPath) throw new PublicArtifactError(`${where}: path must include its type, id, version, and language`);
}

/** Validates the public contract and rejects duplicate artifact identities or object paths. */
export function validateCatalog(catalog) {
  if (!isRecord(catalog) || catalog.catalogVersion !== CATALOG_VERSION || !Array.isArray(catalog.artifacts)) {
    throw new PublicArtifactError(`catalog must use catalogVersion ${CATALOG_VERSION} and contain an artifacts array`);
  }
  for (const field of Object.keys(catalog)) {
    if (!['catalogVersion', 'publishedAt', 'artifacts'].includes(field)) {
      throw new PublicArtifactError(`catalog: unsupported field '${field}'`);
    }
  }
  if (catalog.publishedAt !== undefined && (typeof catalog.publishedAt !== 'string' || Number.isNaN(Date.parse(catalog.publishedAt)))) {
    throw new PublicArtifactError(`catalog: 'publishedAt' must be a date-time string`);
  }

  const identities = new Set();
  const paths = new Set();
  catalog.artifacts.forEach((artifact, index) => {
    validateArtifact(artifact, `catalog.artifacts[${index}]`);
    const identity = identityOf(artifact);
    if (identities.has(identity)) throw new PublicArtifactError(`catalog: duplicate artifact identity '${artifact.type}/${artifact.id}'`);
    if (paths.has(artifact.path)) throw new PublicArtifactError(`catalog: duplicate object path '${artifact.path}'`);
    identities.add(identity);
    paths.add(artifact.path);
  });
  return catalog;
}

function prepareArtifact(source, index) {
  if (!isRecord(source)) throw new PublicArtifactError(`artifacts[${index}]: source must be an object`);
  const { content, ...fields } = source;
  if (!Buffer.isBuffer(content) && !(content instanceof Uint8Array)) {
    throw new PublicArtifactError(`artifacts[${index}]: content must be bytes`);
  }
  const bytes = Buffer.from(content);
  const draft = { ...fields };
  delete draft.path;
  delete draft.version;
  const pendingVersion = 'pending';
  validateArtifact(
    { ...draft, version: pendingVersion, path: `artifacts/${draft.type}/${draft.id}/${pendingVersion}/${draft.language ?? 'und'}/asset` },
    `artifacts[${index}]`,
  );

  const identity = {
    id: draft.id,
    type: draft.type,
    title: draft.title,
    ...(draft.description === undefined ? {} : { description: draft.description }),
    ...(draft.language === undefined ? {} : { language: draft.language }),
    contentType: draft.contentType,
    ...(draft.metadata === undefined ? {} : { metadata: draft.metadata }),
    contentSha256: sha256(bytes),
  };
  const version = sha256(Buffer.from(canonicalJson(identity)));
  const artifact = {
    id: draft.id,
    type: draft.type,
    title: draft.title,
    ...(draft.description === undefined ? {} : { description: draft.description }),
    version,
    ...(draft.language === undefined ? {} : { language: draft.language }),
    contentType: draft.contentType,
    path: `artifacts/${draft.type}/${draft.id}/${version}/${draft.language ?? 'und'}/asset`,
    ...(draft.metadata === undefined ? {} : { metadata: draft.metadata }),
  };
  validateArtifact(artifact, `artifacts[${index}]`);
  return { artifact, bytes };
}

function validatePublishRequest(artifacts, storage, publishedAt) {
  if (!Array.isArray(artifacts) || artifacts.length === 0) throw new PublicArtifactError('at least one artifact is required');
  if (!storage || typeof storage.getObject !== 'function' || typeof storage.putObject !== 'function') {
    throw new PublicArtifactError('storage must implement getObject and putObject');
  }
  if (typeof publishedAt !== 'string' || Number.isNaN(Date.parse(publishedAt))) {
    throw new PublicArtifactError('publishedAt must be a date-time string');
  }
}

function prepareUniqueArtifacts(artifacts) {
  const prepared = artifacts.map(prepareArtifact);
  const incomingIdentities = new Set();
  for (const { artifact } of prepared) {
    const identity = identityOf(artifact);
    if (incomingIdentities.has(identity)) throw new PublicArtifactError(`duplicate artifact identity '${artifact.type}/${artifact.id}'`);
    incomingIdentities.add(identity);
  }
  return prepared;
}

async function loadExistingCatalog(storage) {
  const existingBytes = await storage.getObject('catalog.json');
  let existing = { catalogVersion: CATALOG_VERSION, artifacts: [] };
  if (existingBytes !== null) {
    try {
      existing = JSON.parse(Buffer.from(existingBytes).toString('utf8'));
    } catch (error) {
      throw new PublicArtifactError(`existing catalog is not valid JSON: ${error.message}`);
    }
  }
  validateCatalog(existing);
  return existing;
}

async function verifyPublishedArtifact(item, published, storage, uploads) {
  const { artifact, bytes } = item;
  if (canonicalJson(published) !== canonicalJson(artifact)) {
    throw new PublicArtifactError(`published version '${artifact.type}/${artifact.id}/${artifact.version}' is immutable`);
  }
  const storedBytes = await storage.getObject(artifact.path);
  if (storedBytes !== null && !Buffer.from(storedBytes).equals(bytes)) {
    throw new PublicArtifactError(`published object '${artifact.path}' no longer matches its immutable version`);
  }
  if (storedBytes === null) uploads.push(item);
}

async function addNewArtifact(item, storage, byIdentity, paths, additions, uploads) {
  const { artifact, bytes } = item;
  const pathOwner = paths.get(artifact.path);
  if (pathOwner) throw new PublicArtifactError(`object path '${artifact.path}' is already assigned to another artifact`);
  const storedBytes = await storage.getObject(artifact.path);
  if (storedBytes !== null && !Buffer.from(storedBytes).equals(bytes)) {
    throw new PublicArtifactError(`object path '${artifact.path}' already exists with different content`);
  }
  if (storedBytes === null) uploads.push(item);
  additions.push(artifact);
  byIdentity.set(identityOf(artifact), artifact);
  paths.set(artifact.path, artifact);
}

async function collectCatalogUpdates(prepared, existing, storage) {
  const byIdentity = new Map(existing.artifacts.map((artifact) => [identityOf(artifact), artifact]));
  const paths = new Map(existing.artifacts.map((artifact) => [artifact.path, artifact]));
  const additions = [];
  const uploads = [];

  for (const item of prepared) {
    const published = byIdentity.get(identityOf(item.artifact));
    if (published) {
      await verifyPublishedArtifact(item, published, storage, uploads);
      continue;
    }
    await addNewArtifact(item, storage, byIdentity, paths, additions, uploads);
  }
  return { additions, uploads };
}

async function uploadArtifactObjects(uploads, storage) {
  for (const { artifact, bytes } of uploads) {
    await storage.putObject(artifact.path, bytes, {
      contentType: artifact.contentType,
      cacheControl: 'public, max-age=31536000, immutable',
    });
  }
}

/**
 * Appends immutable artifacts, puts every new object first, and replaces the manifest last.
 * @param {{ artifacts: PublicArtifactSource[], storage: { getObject(key: string): Promise<Uint8Array | null>, putObject(key: string, bytes: Uint8Array, options: { contentType: string, cacheControl: string }): Promise<void> }, publishedAt?: string }} options
 * @returns {Promise<PublicArtifactCatalog>}
 */
export async function publishPublicArtifacts({ artifacts, storage, publishedAt = new Date().toISOString() }) {
  validatePublishRequest(artifacts, storage, publishedAt);
  const prepared = prepareUniqueArtifacts(artifacts);
  const existing = await loadExistingCatalog(storage);
  const { additions, uploads } = await collectCatalogUpdates(prepared, existing, storage);
  await uploadArtifactObjects(uploads, storage);

  const catalog = {
    catalogVersion: CATALOG_VERSION,
    publishedAt,
    artifacts: [...existing.artifacts, ...additions],
  };
  validateCatalog(catalog);
  await storage.putObject('catalog.json', Buffer.from(`${JSON.stringify(catalog, null, 2)}\n`), {
    contentType: 'application/json',
    cacheControl: 'public, max-age=60, must-revalidate',
  });
  return catalog;
}

/** Minimal path-style S3 client for the dedicated MinIO bucket; it intentionally exposes no delete/list operation. */
export class MinioPublicArtifactStorage {
  constructor({ endpoint, accessKey, secretKey, region = 'us-east-1', fetchImpl = globalThis.fetch }) {
    if (!endpoint || !accessKey || !secretKey) throw new PublicArtifactError('MinIO endpoint and publisher credentials are required');
    this.baseUrl = new URL(endpoint.endsWith('/') ? endpoint : `${endpoint}/`);
    if (this.baseUrl.search || this.baseUrl.hash) throw new PublicArtifactError('MinIO endpoint must not contain a query or fragment');
    this.accessKey = accessKey;
    this.secretKey = secretKey;
    this.region = region;
    this.fetchImpl = fetchImpl;
  }

  async getObject(key) {
    const response = await this.request('GET', key);
    if (response.status === 404) return null;
    if (!response.ok) throw new PublicArtifactError(`reading '${key}' answered ${response.status}: ${await response.text()}`);
    return Buffer.from(await response.arrayBuffer());
  }

  async putObject(key, bytes, { contentType, cacheControl }) {
    const response = await this.request('PUT', key, bytes, { 'content-type': contentType, 'cache-control': cacheControl });
    if (!response.ok) throw new PublicArtifactError(`writing '${key}' answered ${response.status}: ${await response.text()}`);
  }

  async request(method, key, body, extraHeaders = {}) {
    if (key !== 'catalog.json') safePath(key, 'S3 object key');
    const url = new URL(`${PUBLIC_ARTIFACTS_BUCKET}/${key}`, this.baseUrl);
    const amzDate = new Date().toISOString().replace(/[:-]|\.\d{3}/g, '');
    const dateStamp = amzDate.slice(0, 8);
    const payloadHash = method === 'GET' ? EMPTY_SHA256 : sha256(body);
    const signed = {
      ...extraHeaders,
      host: url.host,
      'x-amz-content-sha256': payloadHash,
      'x-amz-date': amzDate,
    };
    const canonicalHeaders = Object.keys(signed)
      .sort()
      .map((name) => `${name}:${signed[name].trim().replace(/\s+/g, ' ')}\n`)
      .join('');
    const signedHeaders = Object.keys(signed).sort().join(';');
    const canonicalRequest = [method, url.pathname, '', canonicalHeaders, signedHeaders, payloadHash].join('\n');
    const scope = `${dateStamp}/${this.region}/s3/aws4_request`;
    const stringToSign = `AWS4-HMAC-SHA256\n${amzDate}\n${scope}\n${sha256(Buffer.from(canonicalRequest))}`;
    const hmac = (key, value) => createHmac('sha256', key).update(value).digest();
    const signingKey = hmac(hmac(hmac(hmac(Buffer.from(`AWS4${this.secretKey}`), dateStamp), this.region), 's3'), 'aws4_request');
    const signature = createHmac('sha256', signingKey).update(stringToSign).digest('hex');
    const headers = { ...extraHeaders, 'x-amz-content-sha256': payloadHash, 'x-amz-date': amzDate };
    headers.authorization = `AWS4-HMAC-SHA256 Credential=${this.accessKey}/${scope}, SignedHeaders=${signedHeaders}, Signature=${signature}`;
    return this.fetchImpl(url, { method, headers, ...(method === 'PUT' ? { body } : {}) });
  }
}