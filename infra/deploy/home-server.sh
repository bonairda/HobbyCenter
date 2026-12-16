#!/usr/bin/env bash
# Usa este ordenador como servidor de HobbyCenter para tu móvil, con Tailscale (ADR-119).
# En Windows, con Git Bash, desde la carpeta del proyecto. Necesita Docker Desktop y Tailscale.
#   infra/deploy/home-server.sh install <tu email>   monta el servidor
#   infra/deploy/home-server.sh update               lo actualiza a lo último de main (con copia antes)
#   infra/deploy/home-server.sh app                  compila en GitHub la app Android para esta dirección
#   infra/deploy/home-server.sh start | stop | status
#   infra/deploy/home-server.sh backup               copia ahora la base de datos y los ficheros
#   infra/deploy/home-server.sh restore <copia.sql.gz>
# Claves, configuración y copias: ~/hobbycenter-home (HOBBYCENTER_HOME para otra carpeta).
# HOBBYCENTER_REF instala otra rama en vez de main.
set -euo pipefail
REPO=$(cd "$(dirname "$0")/../.." && pwd)
DIR=${HOBBYCENTER_HOME:-$HOME/hobbycenter-home}
PROJECT=${HOBBYCENTER_PROJECT:-hobbycenter-home}
PORT=8480
REF=${HOBBYCENTER_REF:-origin/main}   # versión que se instala
TS=${TAILSCALE:-$(command -v tailscale || echo "/c/Program Files/Tailscale/tailscale.exe")}

fail() { echo "ERROR: $*" >&2; exit 1; }
compose() {
  # Git Bash no debe convertir las rutas de dentro de los contenedores
  ( cd "$DIR" && MSYS_NO_PATHCONV=1 docker compose -p "$PROJECT" -f docker-compose.yml -f docker-compose.personal.yml \
      -f docker-compose.home.yml "$@" )
}
need_docker() { docker info >/dev/null 2>&1 || fail "Docker no responde. Abre Docker Desktop y repite."; }
need_install() { [ -f "$DIR/.env" ] || fail "Aún no está montado: infra/deploy/home-server.sh install <tu email>"; }

# Nombre de este equipo en tu red: equipo.red.ts.net
host_name() {
  [ -x "$TS" ] || command -v "$TS" >/dev/null || fail "Falta Tailscale: https://tailscale.com/download"
  local name
  name=$("$TS" status --json --peers=false 2>/dev/null | tr -d '\r' \
    | sed -n 's/^ *"DNSName": *"\([^"]*\)\.",*$/\1/p' | head -1) || true
  [[ $name == *.ts.net ]] || fail "Tailscale no está conectado, o no tiene MagicDNS activado."
  echo "$name"
}

build() {
  # Siempre lo que hay en main, aunque la carpeta tenga otra rama o cambios a medias
  git -C "$REPO" fetch -q origin main || echo "Sin conexión con GitHub: se usa el último main conocido"
  echo "== Construyendo la versión $(git -C "$REPO" rev-parse --short "$REF") (la primera vez tarda varios minutos)"
  local part
  for part in backend:backend frontend:web; do
    git -C "$REPO" -c core.autocrlf=false archive --format=tar "$REF:${part%%:*}" \
      | docker build -q -t "hobbycenter-${part##*:}:home" - >/dev/null
  done
}

copy_files() {
  mkdir -p "$DIR/backups"
  local f
  for f in docker-compose.yml docker-compose.personal.yml docker-compose.home.yml personal.caddy \
    personal-env.sh home-backup.sh; do
    git -C "$REPO" -c core.autocrlf=false show "$REF:infra/deploy/$f" > "$DIR/$f"
  done
}

up() {
  compose up -d --remove-orphans
  echo "== Esperando a que arranque"
  local i
  for i in $(seq 60); do
    curl -fs -o /dev/null "http://127.0.0.1:$PORT/actuator/health" && return 0
    sleep 5
  done
  compose logs --tail 40 backend web
  fail "No ha arrancado en 5 minutos; arriba están los últimos mensajes."
}

serve() {
  # La primera vez, Tailscale puede enseñar un enlace para activar HTTPS en tu red
  "$TS" serve --bg --https=443 "http://127.0.0.1:$PORT"
}

backup() {
  compose exec -T backup-db sh /home-backup.sh db-now
  compose exec -T backup-files sh /home-backup.sh files-now
  echo "Copias en $(sed -n 's/^BACKUP_DIR=//p' "$DIR/.env")"
}

case "${1:-}" in
  install)
    ADMIN_EMAIL=${2:?Falta tu email, el de la cuenta de administración}
    need_docker
    HOST=$(host_name)
    build
    copy_files
    if [ ! -f "$DIR/.env" ]; then
      echo "== Claves nuevas en $DIR/.env"
      SITE_ADDRESS=$HOST ADMIN_EMAIL=$ADMIN_EMAIL GHCR_OWNER=local \
        ANDROID_CERT_SHA256=$(git -C "$REPO" show "$REF:infra/deploy/debug-cert.sha256" | tr -d '\r') \
        bash "$DIR/personal-env.sh" > "$DIR/.env.new"
      # Carpeta de las copias: cámbiala por otro disco o una carpeta sincronizada con la nube
      echo "BACKUP_DIR=$(cygpath -m "$DIR" 2>/dev/null || echo "$DIR")/backups" >> "$DIR/.env.new"
      mv "$DIR/.env.new" "$DIR/.env"
    else
      echo "== Se conservan las claves y los datos que ya había"
      sed -i "s/^SITE_ADDRESS=.*/SITE_ADDRESS=$HOST/" "$DIR/.env"
    fi
    bash "$DIR/personal-env.sh" --s3 > "$DIR/s3.json"
    up
    serve
    cat <<FIN

Listo:
  · Web (en cualquier equipo con tu Tailscale): https://$HOST
  · Correos que envía HobbyCenter:              http://localhost:8026
  · Claves y copias:                            $DIR
Siguiente paso: Documentacion/guias/07-servidor-en-casa.md, «Primera vez».
FIN
    ;;
  update)
    need_docker; need_install
    [ -z "$(compose ps -q --status running backup-db)" ] || backup
    build
    copy_files
    up
    echo "Actualizado."
    ;;
  app)
    need_install
    GH=$(command -v gh || echo "/c/Program Files/GitHub CLI/gh.exe")
    cd "$REPO"
    "$GH" variable set HOBBYCENTER_APP_URL --body "https://$(sed -n 's/^SITE_ADDRESS=//p' "$DIR/.env")"
    "$GH" workflow run ci.yml --ref main
    echo "En unos 10 minutos: GitHub › Actions › CI › artefacto «hobbycenter-android»"
    ;;
  start) need_docker; need_install; up; serve ;;
  stop)
    need_docker; need_install
    "$TS" serve --https=443 "http://127.0.0.1:$PORT" off || true
    compose stop
    ;;
  status)
    need_docker; need_install
    compose ps --format 'table {{.Service}}\t{{.Status}}'
    "$TS" serve status || true
    ls -1t "$(sed -n 's/^BACKUP_DIR=//p' "$DIR/.env")"/*.sql.gz 2>/dev/null | head -3 || true
    ;;
  backup) need_docker; need_install; backup ;;
  restore)
    need_docker; need_install
    FILE=${2:?Falta la copia que quieres recuperar (….sql.gz)}
    [ -f "$FILE" ] || fail "No existe $FILE"
    gzip -t "$FILE" || fail "La copia está dañada"
    echo "Se sustituirán TODOS los datos actuales por los de $(basename "$FILE")."
    read -r -p "Escribe «restaurar» para seguir: " answer
    [ "$answer" = restaurar ] || fail "Cancelado: no se ha cambiado nada"
    backup   # por si hubiera que deshacerlo
    trap 'compose start backend' EXIT   # aunque algo falle, HobbyCenter vuelve a arrancar
    compose stop backend
    # Todo o nada: si algo falla, la base de datos se queda como estaba
    { echo 'SET client_min_messages = warning; DROP SCHEMA public CASCADE; CREATE SCHEMA public;'; gunzip -c "$FILE"; } | compose exec -T postgres psql -q -1 -v ON_ERROR_STOP=1 -U hobbycenter -d hobbycenter >/dev/null
    compose exec -T backup-files sh /home-backup.sh files-restore
    up
    echo "Copia restaurada."
    ;;
  *) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
