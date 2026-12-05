#!/usr/bin/env node
/**
 * Publishes recorded tutorials as public catalog artifacts, without writing tenant tutorial entities.
 *
 *   PUBLIC_ARTIFACTS_MINIO_URL=http://localhost:7000 \
 *   PUBLIC_ARTIFACTS_ACCESS_KEY=public-artifact-publisher \
 *   PUBLIC_ARTIFACTS_SECRET_KEY=<publisher-password> \
 *   node apps/processpuzzle-testbed-tutorials/src/publish/publish.mjs [tutorial-name]
 */
import { readdir, readFile, stat } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { MinioPublicArtifactStorage, publishPublicArtifacts } from '../../../../tools/public-artifacts/publish-public-artifacts.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const OUT = path.join(here, '..', '..', 'tmp', 'out');

/** The transcript as the page shows it: the recording's own, without the heading it starts with. */
function transcriptOf(markdown) {
  return markdown.replace(/^#[^\n]*\n+/, '').trim();
}

async function tutorialArtifacts(tutorialKey, language, directory) {
  const info = JSON.parse(await readFile(path.join(directory, 'tutorial.json'), 'utf8'));
  if (info.name !== tutorialKey || info.language !== language || typeof info.title !== 'string') {
    throw new Error(`${tutorialKey}/${language}: tutorial.json does not match its directory or has no title`);
  }
  const transcript = transcriptOf(await readFile(path.join(directory, `${tutorialKey}.md`), 'utf8'));
  const artifacts = [{
    id: tutorialKey,
    type: 'video',
    title: info.title,
    language,
    contentType: 'video/mp4',
    content: await readFile(path.join(directory, `${tutorialKey}.mp4`)),
    metadata: {
      tutorialId: tutorialKey,
      transcript,
      durationSeconds: info.durationSeconds,
      narrated: info.narrated,
    },
  }];

  const captionsPath = path.join(directory, `${tutorialKey}.vtt`);
  if (await stat(captionsPath).catch(() => null)) {
    artifacts.push({
      id: tutorialKey,
      type: 'caption',
      title: info.title,
      language,
      contentType: 'text/vtt',
      content: await readFile(captionsPath),
      metadata: { tutorialId: tutorialKey, format: 'webvtt' },
    });
  }
  return artifacts;
}

async function main() {
  const only = process.argv[2];
  const tutorials = (await readdir(OUT)).filter((name) => !only || name === only);
  const artifacts = [];
  const scope = only ? ` for ${only}` : '';
  if (tutorials.length === 0) throw new Error(`nothing recorded${scope} in ${OUT}`);
  for (const tutorialKey of tutorials) {
    for (const language of await readdir(path.join(OUT, tutorialKey))) {
      const directory = path.join(OUT, tutorialKey, language);
      if (!(await stat(path.join(directory, `${tutorialKey}.mp4`)).catch(() => null))) {
        console.warn(`[publish] ${tutorialKey}/${language}: no video, skipped`);
        continue;
      }
      if (!(await stat(directory)).isDirectory()) continue;
      artifacts.push(...(await tutorialArtifacts(tutorialKey, language, directory)));
    }
  }
  if (artifacts.length === 0) throw new Error(`no recorded videos${scope} in ${OUT}`);

  const storage = new MinioPublicArtifactStorage({
    endpoint: process.env.PUBLIC_ARTIFACTS_MINIO_URL ?? 'http://localhost:7000',
    accessKey: process.env.PUBLIC_ARTIFACTS_ACCESS_KEY ?? 'public-artifact-publisher',
    secretKey: process.env.PUBLIC_ARTIFACTS_SECRET_KEY ?? process.env.AWS_SECRET_ACCESS_KEY,
  });
  const catalog = await publishPublicArtifacts({ artifacts, storage });
  console.log(`[publish] published ${artifacts.length} artifacts; catalog now contains ${catalog.artifacts.length} versions`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
