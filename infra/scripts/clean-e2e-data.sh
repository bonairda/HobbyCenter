#!/usr/bin/env bash
# Retira los datos de prueba que acumulan los E2E en la base de datos LOCAL (ADR-109).
# Uso (desde la raíz del repositorio): bash infra/scripts/clean-e2e-data.sh
# Solo actúa sobre el Postgres del docker-compose local; nunca contra staging ni producción.
set -euo pipefail
cd "$(dirname "$0")/../.."
docker compose -f infra/docker-compose.yml exec -T postgres \
  psql -U hobbycenter -d hobbycenter -v ON_ERROR_STOP=1 < infra/scripts/clean-e2e-data.sql
echo "Datos de prueba de los E2E retirados."
