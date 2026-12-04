import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const workspaceRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..', '..', '..');

async function workspaceFile(relativePath) {
  return readFile(path.join(workspaceRoot, relativePath), 'utf8');
}

function nginxLocation(config, name) {
  const locationStart = config.indexOf(`location ${name} {`);
  if (locationStart < 0) return undefined;
  const bodyStart = config.indexOf('{', locationStart) + 1;
  let depth = 1;

  for (let index = bodyStart; index < config.length; index += 1) {
    if (config[index] === '{') depth += 1;
    if (config[index] === '}') {
      depth -= 1;
      if (depth === 0) return config.slice(bodyStart, index);
    }
  }
  return undefined;
}

test('custom and Testbed development proxies target the public artifact bucket', async () => {
  const configs = [
    'apps/processpuzzle-custom-frontend/proxy.conf.json',
    'external/processpuzzle-core/apps/processpuzzle-testbed-frontend/proxy.conf.json',
  ];

  for (const relativePath of configs) {
    const config = JSON.parse(await workspaceFile(relativePath));
    assert.deepEqual(config['/public-artifacts/**'], {
      secure: false,
      changeOrigin: true,
      target: 'http://localhost:7000',
      pathRewrite: { '^/public-artifacts': '/processpuzzle-public-artifacts' },
      logLevel: 'debug',
    });
  }
});

test('custom and Testbed Nginx routes proxy only reads and preserve the object-store 404', async () => {
  const configs = [
    'tools/docker/processpuzzle-custom-frontend/nginx.conf',
    'external/processpuzzle-core/tools/docker/processpuzzle-testbed-frontend/nginx.conf',
  ];

  for (const relativePath of configs) {
    const config = await workspaceFile(relativePath);
    const route = nginxLocation(config, '/public-artifacts/');
    assert.ok(route, `${relativePath} must have a public-artifacts location`);
    assert.match(route, /limit_except GET HEAD\s*\{\s*deny all;/);
    assert.match(route, /rewrite \^\/public-artifacts\/\(\.\*\)\$ \/processpuzzle-public-artifacts\/\$1 break;/);
    assert.match(route, /proxy_pass \$public_artifacts_upstream;/);
    assert.doesNotMatch(route, /try_files/);
  }
});