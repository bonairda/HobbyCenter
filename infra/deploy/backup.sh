#!/usr/bin/env sh
# Copia de seguridad diaria de PostgreSQL (ADR-041). Programar en el servidor:
#   15 3 * * * cd /opt/hobbycenter && ./backup.sh >> backups/backup.log 2>&1
# Guarda un pg_dump comprimido en ./backups (retención local BACKUP_RETENTION_DAYS) y,
# si hay credenciales, lo sube al bucket de R2 BACKUP_S3_BUCKET.
set -eu
cd "$(dirname "$0")"
set -a
. ./.env
set +a

STAMP=$(date -u +%Y%m%dT%H%M%SZ)
FILE="hobbycenter-$STAMP.sql.gz"
mkdir -p backups

docker compose exec -T postgres pg_dump -U hobbycenter -d hobbycenter --no-owner --clean --if-exists \
  | gzip -9 > "backups/$FILE"
echo "$(date -u) backup creado: backups/$FILE ($(du -h "backups/$FILE" | cut -f1))"

if [ -n "${BACKUP_S3_ACCESS_KEY:-}" ] && [ -n "${BACKUP_S3_SECRET_KEY:-}" ]; then
  docker run --rm -v "$PWD/backups:/backups:ro" \
    -e AWS_ACCESS_KEY_ID="$BACKUP_S3_ACCESS_KEY" -e AWS_SECRET_ACCESS_KEY="$BACKUP_S3_SECRET_KEY" \
    -e AWS_DEFAULT_REGION=auto \
    amazon/aws-cli:2.27.0 s3 cp "/backups/$FILE" "s3://$BACKUP_S3_BUCKET/postgres/$FILE" \
    --endpoint-url "$S3_ENDPOINT"
  echo "$(date -u) subido a s3://$BACKUP_S3_BUCKET/postgres/$FILE"
fi

find backups -name 'hobbycenter-*.sql.gz' -mtime +"${BACKUP_RETENTION_DAYS:-14}" -delete
