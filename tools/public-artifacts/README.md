# Public Artifact Catalog

The generic ProcessPuzzle catalog is stored as `catalog.json` and immutable objects in the
`processpuzzle-public-artifacts` MinIO bucket. Each entry has a stable `id`, open-ended `type`,
`title`, `version`, `contentType`, bucket-relative `path`, and optional `description`, `language`,
and JSON-object `metadata` fields. `metadata` is where consumers can keep type-specific data such as
a tutorial transcript without making it part of the shared contract.

```json
{
  "catalogVersion": 1,
  "publishedAt": "2026-12-01T10:00:00.000Z",
  "artifacts": [
    {
      "id": "designer-basics",
      "type": "video",
      "title": "Designer basics",
      "version": "<sha256>",
      "language": "en",
      "contentType": "video/mp4",
      "path": "artifacts/video/designer-basics/<sha256>/en/asset",
      "metadata": { "tutorialId": "designer-basics", "transcript": "..." }
    }
  ]
}
```

`publish-public-artifacts.mjs` validates identities, metadata and paths, derives a content-based
version, keeps prior catalog entries and objects, and uploads new objects before replacing the
short-cache `catalog.json`. Its storage interface only has read and write operations; it cannot
delete published objects. The Testbed tutorials publisher supplies the first catalog records:

```powershell
$env:PUBLIC_ARTIFACTS_MINIO_URL = 'http://localhost:7000'
$env:PUBLIC_ARTIFACTS_ACCESS_KEY = 'public-artifact-publisher'
$env:PUBLIC_ARTIFACTS_SECRET_KEY = '<MINIO_PUBLIC_ARTIFACT_PUBLISHER_PASSWORD>'
node external/processpuzzle-core/apps/processpuzzle-testbed-tutorials/src/publish/publish.mjs
```

The MinIO identity is optional and scoped to this bucket. It may list the bucket and get/put objects,
but it cannot access other buckets or delete objects. The bucket is intentionally anonymous
read-only; publish only material approved for every custom application to access.