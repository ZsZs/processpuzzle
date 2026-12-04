#!/bin/sh
set -e

# -- Required credentials, checked before anything starts ----------------------
# Deliberately up here rather than inline at the `mc admin user add` call below, which runs after
# the server is already up: a missing secret should fail before the first byte is written, not
# half-way through initialization. The service account is created once, so a fallback's failure
# mode is a MinIO user called springboot/springboot123 on a host reachable from the internet. The
# compose files no longer default these either, so this is the last layer that could turn a
# forgotten deployment secret into a plausible wrong value.
#
# MINIO_SERVICE_USER deliberately keeps its default: it is a name, not a credential, and every
# backend's MINIO_ACCESS_KEY agrees with it.
: "${MINIO_ROOT_USER:?MINIO_ROOT_USER must be set}"
: "${MINIO_ROOT_PASSWORD:?MINIO_ROOT_PASSWORD must be set}"
: "${MINIO_SERVICE_PASSWORD:?MINIO_SERVICE_PASSWORD must be set; the Spring Boot service account is created on first start and its password becomes each backend MINIO_SECRET_KEY}"

# ── Configuration ──────────────────────────────────────────────────────────────
MINIO_ALIAS="local"
MINIO_ENDPOINT="http://localhost:9000"

# One MinIO serves every application stack, isolated by bucket prefix: bucket names are
# <stack-prefix>-<purpose>, and the prefix is each backend MINIO_BUCKET_PREFIX. See
# docs/application-stacks.md.
#
# PURPOSES must match minio.buckets in libs/java-shared/processpuzzle-store/src/main/resources/
# minio-config.yaml. This script used to create two of the eight; the other six worked anyway,
# because UploadObject asks CreateBucket for whatever bucket it needs and MinIO makes it on the
# spot. So the list here is a convenience — a console with the expected buckets already in it — and
# not a precondition. Adding a purpose to minio-config.yaml without adding it here is not a bug.
# The fixed Testbed and Admin prefixes, plus the shared Custom namespace. Customer backends use the
# Custom prefix and are isolated by their authenticated organization key. Biz storage remains
# intentionally undecided because it has no durable domain data.
STACK_PREFIXES="processpuzzle-testbed processpuzzle-admin processpuzzle-custom"
PURPOSES="configuration text images documents audio video archives logs"

BUCKETS=""
for PREFIX in ${STACK_PREFIXES}; do
  for PURPOSE in ${PURPOSES}; do
    BUCKETS="${BUCKETS} ${PREFIX}-${PURPOSE}"
  done
done

# ── Start MinIO server in background ──────────────────────────────────────────
echo "Starting MinIO server..."
minio server /data --console-address ":9001" &
MINIO_PID=$!

# ── Wait for MinIO to be ready ────────────────────────────────────────────────
echo "Waiting for MinIO to be ready..."
until mc alias set "${MINIO_ALIAS}" "${MINIO_ENDPOINT}" \
  "${MINIO_ROOT_USER}" "${MINIO_ROOT_PASSWORD}" > /dev/null 2>&1; do
  echo "  MinIO not ready yet, retrying in 1s..."
  sleep 1
done
echo "MinIO is ready."

# ── Create buckets with private policy ────────────────────────────────────────
for BUCKET in ${BUCKETS}; do
  if mc ls "${MINIO_ALIAS}/${BUCKET}" > /dev/null 2>&1; then
    echo "Bucket '${BUCKET}' already exists, skipping."
  else
    echo "Creating bucket '${BUCKET}'..."
    mc mb "${MINIO_ALIAS}/${BUCKET}"

    # Private policy — no anonymous access
    mc anonymous set none "${MINIO_ALIAS}/${BUCKET}"

    echo "Bucket '${BUCKET}' created with private policy."
  fi
done

# ── Business Starter registry ─────────────────────────────────────────────────
# One bucket shared by every stack, unlike the per-stack buckets above: the registry belongs to no
# stack. Anonymous *read* is the design — the Biz frontend reads catalog.json straight from it and
# every backend fetches bundles over plain HTTP — and only CI writes. See
# docs/business-starters/business-starters-design.md §5.
STARTERS_BUCKET="processpuzzle-starters"
if ! mc ls "${MINIO_ALIAS}/${STARTERS_BUCKET}" > /dev/null 2>&1; then
  echo "Creating bucket '${STARTERS_BUCKET}'..."
  mc mb "${MINIO_ALIAS}/${STARTERS_BUCKET}"
fi
# Reapplied on every start, so a bucket created by hand still ends up public-read.
mc anonymous set download "${MINIO_ALIAS}/${STARTERS_BUCKET}"
echo "Bucket '${STARTERS_BUCKET}' is public-read."

# The CI publisher may write the registry bucket and nothing else. Optional: an environment
# that does not publish starters (local, ci) simply leaves the password unset.
if [ -n "${MINIO_STARTER_PUBLISHER_PASSWORD}" ]; then
  PUBLISHER_USER="${MINIO_STARTER_PUBLISHER_USER:-starter-publisher}"
  cat > /tmp/starter-publisher-policy.json <<POLICY
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Action": ["s3:ListBucket", "s3:GetBucketLocation"],
      "Resource": ["arn:aws:s3:::${STARTERS_BUCKET}"] },
    { "Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject"],
      "Resource": ["arn:aws:s3:::${STARTERS_BUCKET}/*"] }
  ]
}
POLICY
  mc admin policy create "${MINIO_ALIAS}" starter-publisher /tmp/starter-publisher-policy.json
  if mc admin user info "${MINIO_ALIAS}" "${PUBLISHER_USER}" > /dev/null 2>&1; then
    mc admin user remove "${MINIO_ALIAS}" "${PUBLISHER_USER}"
  fi
  mc admin user add "${MINIO_ALIAS}" "${PUBLISHER_USER}" "${MINIO_STARTER_PUBLISHER_PASSWORD}"
  mc admin policy attach "${MINIO_ALIAS}" starter-publisher --user "${PUBLISHER_USER}"
  echo "Starter publisher account '${PUBLISHER_USER}' reconciled."
fi

# ── Shared public artifact catalog ────────────────────────────────────────────
# ProcessPuzzle-published assets are intentionally public-read. The optional publisher can read and
# write this bucket only; it has no list or delete permission, and application routes are read-only.
PUBLIC_ARTIFACTS_BUCKET="processpuzzle-public-artifacts"
if ! mc ls "${MINIO_ALIAS}/${PUBLIC_ARTIFACTS_BUCKET}" > /dev/null 2>&1; then
  echo "Creating bucket '${PUBLIC_ARTIFACTS_BUCKET}'..."
  mc mb "${MINIO_ALIAS}/${PUBLIC_ARTIFACTS_BUCKET}"
fi
mc anonymous set download "${MINIO_ALIAS}/${PUBLIC_ARTIFACTS_BUCKET}"
echo "Bucket '${PUBLIC_ARTIFACTS_BUCKET}' is public-read."

if [ -n "${MINIO_PUBLIC_ARTIFACT_PUBLISHER_PASSWORD:-}" ]; then
  PUBLISHER_USER="${MINIO_PUBLIC_ARTIFACT_PUBLISHER_USER:-public-artifact-publisher}"
  cat > /tmp/public-artifact-publisher-policy.json <<POLICY
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Action": ["s3:ListBucket"],
      "Resource": ["arn:aws:s3:::${PUBLIC_ARTIFACTS_BUCKET}"] },
    { "Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject"],
      "Resource": ["arn:aws:s3:::${PUBLIC_ARTIFACTS_BUCKET}/*"] }
  ]
}
POLICY
  mc admin policy create "${MINIO_ALIAS}" public-artifact-publisher /tmp/public-artifact-publisher-policy.json
  if mc admin user info "${MINIO_ALIAS}" "${PUBLISHER_USER}" > /dev/null 2>&1; then
    mc admin user remove "${MINIO_ALIAS}" "${PUBLISHER_USER}"
  fi
  mc admin user add "${MINIO_ALIAS}" "${PUBLISHER_USER}" "${MINIO_PUBLIC_ARTIFACT_PUBLISHER_PASSWORD}"
  mc admin policy attach "${MINIO_ALIAS}" public-artifact-publisher --user "${PUBLISHER_USER}"
  echo "Public artifact publisher account '${PUBLISHER_USER}' reconciled."
fi

# ── Reconcile the dedicated Spring Boot service account ───────────────────────
# `mc admin user add` refuses an existing access key, which left a persisted user on
# its old password after MINIO_SERVICE_PASSWORD was rotated. Recreate it so this
# container's configured credential is always the credential the backend must use.
SERVICE_USER="${MINIO_SERVICE_USER:-springboot}"
if mc admin user info "${MINIO_ALIAS}" "${SERVICE_USER}" > /dev/null 2>&1; then
  echo "Replacing existing Spring Boot service account..."
  mc admin user remove "${MINIO_ALIAS}" "${SERVICE_USER}"
fi

echo "Creating Spring Boot service account..."
mc admin user add "${MINIO_ALIAS}" \
  "${SERVICE_USER}" \
  "${MINIO_SERVICE_PASSWORD}"

# Attach readwrite policy to service account
mc admin policy attach "${MINIO_ALIAS}" readwrite \
  --user "${SERVICE_USER}"

echo "✅ MinIO initialization complete."
echo "   Buckets: ${BUCKETS}"
echo "   Service account: ${MINIO_SERVICE_USER:-springboot}"

# ── Hand off to MinIO process ─────────────────────────────────────────────────
wait ${MINIO_PID}
