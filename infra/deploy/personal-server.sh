#!/usr/bin/env bash
# Monta tu servidor personal de HobbyCenter en un VPS Ubuntu nuevo (ADR-118). Se ejecuta en tu
# ordenador (en Windows, con Git Bash) desde la carpeta del proyecto y hace todo:
#   1. crea la clave con la que GitHub despliega y prepara el servidor por SSH
#   2. configura GitHub: servidor de staging y dirección que carga la app Android
#   3. lanza el despliegue y la compilación de la app
# Uso: infra/deploy/personal-server.sh                  (muestra la clave que pide el proveedor)
#      infra/deploy/personal-server.sh <IP del servidor> <tu email> [dominio]
# Sin dominio usa uno gratuito que apunta a la IP (sslip.io). Se puede repetir.
set -euo pipefail

# Tu clave para entrar como administrador; la de GitHub (más abajo) es otra y solo despliega
ADMIN_KEY="$HOME/.ssh/hobbycenter_admin"
mkdir -p "$HOME/.ssh"
[ -f "$ADMIN_KEY" ] || ssh-keygen -q -t ed25519 -N '' -C hobbycenter-admin -f "$ADMIN_KEY"
if [ $# -eq 0 ]; then
  echo "Pega esta clave pública (SSH key) al crear el servidor y vuelve a ejecutar esto con su IP y tu email:"
  echo
  cat "$ADMIN_KEY.pub"
  exit 0
fi

IP=$1
ADMIN_EMAIL=${2:?Falta tu email, el de la cuenta de administración}
[[ $IP =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "La IP debe ser IPv4: $IP"; exit 1; }
SITE_ADDRESS=${3:-hobbycenter.${IP//./-}.sslip.io}
cd "$(dirname "$0")/../.."

GH=$(command -v gh || echo "/c/Program Files/GitHub CLI/gh.exe")
"$GH" auth status >/dev/null 2>&1 || { echo "Entra antes en GitHub con: gh auth login"; exit 1; }
GHCR_OWNER=$("$GH" repo view --json owner -q .owner.login | tr '[:upper:]' '[:lower:]')

KEY="$HOME/.ssh/hobbycenter_deploy"
[ -f "$KEY" ] || ssh-keygen -q -t ed25519 -N '' -C hobbycenter-deploy -f "$KEY"

# Huella de la clave con la que se firma la app de pruebas (frontend/android/app/debug.keystore)
ANDROID_CERT_SHA256=$(cat infra/deploy/debug-cert.sha256)

echo "== Preparando el servidor $IP"
SSH_OPTIONS=(-i "$ADMIN_KEY" -o StrictHostKeyChecking=accept-new)
ssh "${SSH_OPTIONS[@]}" "root@$IP" 'mkdir -p /opt/hobbycenter'
( cd infra/deploy && tar -cf - docker-compose.yml docker-compose.personal.yml personal.caddy backup.sh \
    setup-personal.sh personal-env.sh ) | ssh "${SSH_OPTIONS[@]}" "root@$IP" 'tar -xf - -C /opt/hobbycenter --no-same-owner'
ssh "${SSH_OPTIONS[@]}" "root@$IP" \
  "$(printf 'SITE_ADDRESS=%q ADMIN_EMAIL=%q GHCR_OWNER=%q DEPLOY_PUBLIC_KEY=%q ANDROID_CERT_SHA256=%q bash /opt/hobbycenter/setup-personal.sh' \
    "$SITE_ADDRESS" "$ADMIN_EMAIL" "$GHCR_OWNER" "$(cat "$KEY.pub")" "$ANDROID_CERT_SHA256")"

echo "== Configurando GitHub"
"$GH" variable set STAGING_HOST --body "$IP"
"$GH" variable set HOBBYCENTER_APP_URL --body "https://$SITE_ADDRESS"
"$GH" secret set STAGING_SSH_KEY < "$KEY"

echo "== Lanzando el despliegue y la compilación de la app"
"$GH" workflow run deploy.yml --ref main -f target=staging
"$GH" workflow run ci.yml --ref main

cat <<FIN

Listo. En unos 10 minutos:
  · Web:    https://$SITE_ADDRESS
  · App:    artefacto «hobbycenter-android» del último CI en GitHub › Actions
  · Correo: ssh -i ~/.ssh/hobbycenter_admin -N -L 8026:localhost:8025 root@$IP   y abre http://localhost:8026
Siguiente paso: Documentacion/guias/06-servidor-personal.md, «Primera vez».
FIN
