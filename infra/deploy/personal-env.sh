#!/usr/bin/env bash
# Escribe por la salida el .env de un servidor personal con claves nuevas (ADR-118).
# Con --s3 escribe s3.json (usuario del almacén) con las claves del .env que ya existe.
set -euo pipefail
cd "$(dirname "$0")"

if [ "${1:-}" = "--s3" ]; then
  access=$(sed -n 's/^S3_ACCESS_KEY=//p' .env)
  secret=$(sed -n 's/^S3_SECRET_KEY=//p' .env)
  printf '{"identities":[{"name":"hobbycenter","credentials":[{"accessKey":"%s","secretKey":"%s"}],"actions":["Admin","Read","Write","List","Tagging"]}]}\n' \
    "$access" "$secret"
  exit 0
fi

: "${SITE_ADDRESS:?}" "${ADMIN_EMAIL:?}" "${GHCR_OWNER:?}"
b64url() { base64 | tr -d '\n=' | tr '/+' '_-'; }
key=$(openssl ecparam -name prime256v1 -genkey -noout)
vapid_public=$(openssl ec -pubout -outform DER 2>/dev/null <<< "$key" | tail -c 65 | b64url)
vapid_private=$(openssl ec -outform DER 2>/dev/null <<< "$key" | tail -c +8 | head -c 32 | b64url)

cat <<ENV
COMPOSE_FILE=docker-compose.yml:docker-compose.personal.yml
GHCR_OWNER=$GHCR_OWNER
IMAGE_TAG=latest
SITE_ADDRESS=$SITE_ADDRESS
ACME_EMAIL=${ACME_EMAIL:-}
POSTGRES_PASSWORD=$(openssl rand -hex 24)
JWT_SECRET=$(openssl rand -base64 48)
INTEGRATION_ENCRYPTION_KEY=$(openssl rand -base64 32)
COOKIE_SECURE=true
BOOTSTRAP_ADMIN_EMAILS=$ADMIN_EMAIL
S3_ACCESS_KEY=$(openssl rand -hex 10)
S3_SECRET_KEY=$(openssl rand -hex 24)
VAPID_PUBLIC_KEY=$vapid_public
VAPID_PRIVATE_KEY=$vapid_private
VAPID_SUBJECT=https://$SITE_ADDRESS
ANDROID_CERT_SHA256=${ANDROID_CERT_SHA256:-}
BACKUP_RETENTION_DAYS=14
ENV
