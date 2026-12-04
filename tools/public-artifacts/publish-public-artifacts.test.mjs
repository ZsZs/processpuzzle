import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MinioPublicArtifactStorage, PublicArtifactError, publishPublicArtifacts } from './publish-public-artifacts.mjs';

class MemoryStorage {
  objects = new Map();
  puts = [];

  async getObject(key) {
    return this.objects.get(key) ?? null;
  }

  async putObject(key, bytes, options) {
    this.puts.push({ key, options });
    this.objects.set(key, Buffer.from(bytes));
  }
}

const video = (overrides = {}) => ({
  id: 'designer-basics',
  type: 'video',
  title: 'Designer basics',
  language: 'en',
  contentType: 'video/mp4',
  content: Buffer.from('video bytes'),
  metadata: { transcript: 'Welcome to Designer.' },
  ...overrides,
});

test('uploads immutable objects before publishing the manifest', async () => {
  const storage = new MemoryStorage();
  const catalog = await publishPublicArtifacts({ artifacts: [video()], storage, publishedAt: '2026-12-01T10:00:00.000Z' });

  assert.equal(catalog.catalogVersion, 1);
  assert.equal(catalog.artifacts.length, 1);
  assert.match(catalog.artifacts[0].path, /^artifacts\/video\/designer-basics\/[a-f0-9]{64}\/en\/asset$/);
  assert.deepEqual(storage.puts.map((put) => put.key), [catalog.artifacts[0].path, 'catalog.json']);
  assert.equal(storage.puts[0].options.cacheControl, 'public, max-age=31536000, immutable');
  assert.equal(storage.puts[1].options.cacheControl, 'public, max-age=60, must-revalidate');
});

test('retains old versions and never deletes published objects', async () => {
  const storage = new MemoryStorage();
  const first = await publishPublicArtifacts({ artifacts: [video()], storage });
  const oldPath = first.artifacts[0].path;
  const second = await publishPublicArtifacts({ artifacts: [video({ content: Buffer.from('new video bytes') })], storage });

  assert.equal(second.artifacts.length, 2);
  assert.equal(second.artifacts[0].path, oldPath);
  assert.ok(storage.objects.has(oldPath));
  assert.equal(storage.puts.some(({ key }) => key.startsWith('DELETE:')), false);
});

test('allows locale variants for one artifact and repairs a missing immutable object', async () => {
  const storage = new MemoryStorage();
  const english = await publishPublicArtifacts({ artifacts: [video()], storage });
  const french = await publishPublicArtifacts({ artifacts: [video({ language: 'fr', title: 'Les bases du concepteur' })], storage });
  const frenchPath = french.artifacts[1].path;
  storage.objects.delete(frenchPath);
  storage.puts.length = 0;

  const repaired = await publishPublicArtifacts({ artifacts: [video({ language: 'fr', title: 'Les bases du concepteur' })], storage });
  assert.equal(english.artifacts.length, 1);
  assert.equal(repaired.artifacts.length, 2);
  assert.deepEqual(storage.puts.map((put) => put.key), [frenchPath, 'catalog.json']);
  assert.ok(storage.objects.has(frenchPath));
});

test('rejects duplicate artifact identities before writing anything', async () => {
  const storage = new MemoryStorage();
  await assert.rejects(
    publishPublicArtifacts({ artifacts: [video(), video()], storage }),
    (error) => error instanceof PublicArtifactError && error.message.includes('duplicate artifact identity'),
  );
  assert.deepEqual(storage.puts, []);
});

test('rejects an existing catalog with an unsafe object path before publishing', async () => {
  const storage = new MemoryStorage();
  storage.objects.set(
    'catalog.json',
    Buffer.from(JSON.stringify({
      catalogVersion: 1,
      artifacts: [{
        id: 'legacy',
        type: 'video',
        title: 'Legacy',
        version: 'v1',
        language: 'en',
        contentType: 'video/mp4',
        path: '../private/video.mp4',
      }],
    })),
  );

  await assert.rejects(publishPublicArtifacts({ artifacts: [video()], storage }), /unsafe relative object path/);
  assert.deepEqual(storage.puts, []);
});

test('refuses to overwrite a previously existing immutable object key', async () => {
  const firstStorage = new MemoryStorage();
  const first = await publishPublicArtifacts({ artifacts: [video()], storage: firstStorage });
  const storage = new MemoryStorage();
  storage.objects.set(first.artifacts[0].path, Buffer.from('different bytes'));

  await assert.rejects(publishPublicArtifacts({ artifacts: [video()], storage }), /already exists with different content/);
  assert.deepEqual(storage.puts, []);
});

test('accepts open-ended artifact kinds and rejects non-JSON metadata', async () => {
  const storage = new MemoryStorage();
  const catalog = await publishPublicArtifacts({
    artifacts: [video({ type: 'workflow-recording', metadata: { format: 'mp4', tags: ['process', 'design'] } })],
    storage,
  });
  assert.equal(catalog.artifacts[0].type, 'workflow-recording');

  await assert.rejects(
    publishPublicArtifacts({ artifacts: [video({ metadata: ['not', 'an object'] })], storage: new MemoryStorage() }),
    /metadata must be a JSON object/,
  );
});

test('MinIO storage confines signed requests to the public-artifact bucket and has no delete operation', async () => {
  const requests = [];
  const storage = new MinioPublicArtifactStorage({
    endpoint: 'https://minio:9000',
    accessKey: 'publisher',
    secretKey: 'secret',
    fetchImpl: async (url, options) => {
      requests.push({ url: url.toString(), options });
      return new Response(null, { status: options.method === 'GET' ? 404 : 200 });
    },
  });

  assert.equal(await storage.getObject('catalog.json'), null);
  await storage.putObject('artifacts/video/designer-basics/version/en/asset', Buffer.from('video'), {
    contentType: 'video/mp4',
    cacheControl: 'public, max-age=31536000, immutable',
  });

  assert.equal(requests.length, 2);
  assert.deepEqual(requests.map(({ options }) => options.method), ['GET', 'PUT']);
  assert.ok(requests.every(({ url }) => url.startsWith('https://minio:9000/processpuzzle-public-artifacts/')));
  assert.ok(requests.every(({ options }) => options.headers.authorization.startsWith('AWS4-HMAC-SHA256')));
  assert.equal(storage.deleteObject, undefined);
  await assert.rejects(storage.getObject('../private/object'), /unsafe relative object path/);
});