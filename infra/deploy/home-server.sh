#!/usr/bin/env bash
# Usa este ordenador como servidor de HobbyCenter para tu móvil, con Tailscale (ADR-119).
# En Windows, con Git Bash, desde la carpeta del proyecto. Necesita Docker Desktop y Tailscale.
#   infra/deploy/home-server.sh install <tu email>   monta el servidor
#   infra/deploy/home-server.sh update               lo actualiza a lo último de main (con copia antes)
#   infra/deploy/home-server.sh app                  genera la app Android (APK) y la deja en Descargas
#   infra/deploy/home-server.sh start | stop | status
#   infra/deploy/home-server.sh logs | errors | usage   registro en directo, errores de 24 h y consumo
#   infra/deploy/home-server.sh backup               copia ahora la base de datos y los ficheros
#   infra/deploy/home-server.sh restore [copia.sql.gz]  sin copia, deja elegir una
#   infra/deploy/home-server.sh backup-dir <carpeta>    guarda las copias en otro disco o en la nube
#   infra/deploy/home-server.sh public [on|off]      deja entrar sin Tailscale, desde internet (o lo quita)
#   infra/deploy/home-server.sh mail                 envía los correos de verdad (p. ej., con Gmail)
#   infra/deploy/home-server.sh push                 activa los avisos de la app Android (Firebase)
#   infra/deploy/home-server.sh google               permite entrar con Google
#   infra/deploy/home-server.sh open | mailbox       abre HobbyCenter o el buzón en el navegador
# En Windows, la carpeta «Servidor» tiene un acceso de doble clic para cada orden.
# Claves, configuración y copias: ~/hobbycenter-home (HOBBYCENTER_HOME para otra carpeta).
# HOBBYCENTER_REF instala otra rama en vez de main.
set -euo pipefail
REPO=$(cd "$(dirname "$0")/../.." && pwd)
DIR=${HOBBYCENTER_HOME:-$HOME/hobbycenter-home}
PROJECT=${HOBBYCENTER_PROJECT:-hobbycenter-home}
export WEB_PORT=${WEB_PORT:-8480} MAILBOX_PORT=${MAILBOX_PORT:-8026}   # solo en este equipo
PORT=$WEB_PORT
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

# Valor de una clave del .env
setting() { sed -n "s|^$1=||p" "$DIR/.env" | tail -1; }
# Cambia o añade una clave del .env (el valor no se enseña ni pasa por sed)
set_setting() {
  local tmp="$DIR/.env.new"
  { grep -v "^$1=" "$DIR/.env" || true; printf '%s=%s\n' "$1" "$2"; } > "$tmp"
  mv "$tmp" "$DIR/.env"
}
open_url() { if command -v explorer.exe >/dev/null; then explorer.exe "$1" || true; else echo "$1"; fi; }

find_gh() { GH=$(command -v gh || echo "/c/Program Files/GitHub CLI/gh.exe"); }

last_build() {
  "$GH" run list --workflow android.yml --event workflow_dispatch --limit 1 --json databaseId --jq '.[0].databaseId // 0'
}

# Compila la app en GitHub para la dirección de este servidor, espera y deja el APK en Descargas (ADR-125)
build_app() {
  cd "$REPO"
  "$GH" auth status >/dev/null 2>&1 || fail "Entra en GitHub antes: gh auth login"
  local before run i tmp apk out="${DOWNLOADS:-$HOME/Downloads}/HobbyCenter.apk"
  "$GH" variable set HOBBYCENTER_APP_URL --body "https://$(setting SITE_ADDRESS)"
  before=$(last_build)
  "$GH" workflow run android.yml --ref main
  run=$before
  for i in $(seq 30); do
    run=$(last_build)
    [ "$run" = "$before" ] || break
    sleep 2
  done
  [ "$run" != "$before" ] || fail "GitHub no ha empezado a compilar. Míralo en GitHub › Actions › App Android"
  echo "== Compilando la app en GitHub: tarda unos minutos. No cierres la ventana"
  "$GH" run watch "$run" --exit-status --interval 15 >/dev/null \
    || fail "La compilación ha fallado. Míralo con: gh run view $run --log-failed"
  tmp=$(mktemp -d)
  "$GH" run download "$run" --name hobbycenter-android --dir "$tmp"
  apk=$(find "$tmp" -name '*.apk' | head -1)
  [ -n "$apk" ] || fail "GitHub no ha devuelto ningún APK"
  mkdir -p "$(dirname "$out")"
  cp "$apk" "$out"
  rm -r "$tmp"
  cat <<FIN

APK listo en Descargas: $(basename "$out")
  1. Pásalo al móvil: por cable, con Google Drive o enviándotelo por un chat
  2. Ábrelo en el móvil y acepta instalar desde esa aplicación si lo pregunta
  Se instala encima de la que tienes: no la desinstales, no se pierde nada.
FIN
  # En Windows abre Descargas con el fichero marcado (explorer devuelve siempre error)
  if command -v cygpath >/dev/null && [ -z "${DOWNLOADS:-}" ]; then
    explorer.exe "/select,$(cygpath -w "$out")" || true
  fi
}

# Busca en Descargas el .json más reciente con ese contenido; si no está, pide la ruta. Queda en FOUND
ask_json() {
  local what=$1 pattern=$2 f
  FOUND=
  while IFS= read -r f; do
    if grep -qE "$pattern" "$f" 2>/dev/null; then FOUND=$f; break; fi
  done < <(ls -1t "${DOWNLOADS:-$HOME/Downloads}"/*.json 2>/dev/null)
  if [ -n "$FOUND" ]; then
    echo "$what: $(basename "$FOUND") (en Descargas)"
    read -r -p "Pulsa Intro para usarlo, o arrastra aquí otro: " f
  else
    read -r -p "$what: arrastra aquí el fichero y pulsa Intro: " f
  fi
  f=${f//\"/}
  if [ -n "$f" ]; then
    command -v cygpath >/dev/null && f=$(cygpath -u "$f")
    FOUND=$f
  fi
  [ -n "$FOUND" ] && [ -f "$FOUND" ] || fail "Cancelado: no se ha cambiado nada"
  grep -qE "$pattern" "$FOUND" || fail "$(basename "$FOUND") no es el fichero que hace falta ($what)"
}

json_field() { sed -n "s/.*\"$1\" *: *\"\([^\"]*\)\".*/\1/p" "$2" | head -1; }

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
  OLD_IMAGES=$(docker images -q hobbycenter-backend:home; docker images -q hobbycenter-web:home)
  local part
  for part in backend:backend frontend:web; do
    git -C "$REPO" -c core.autocrlf=false archive --format=tar "$REF:${part%%:*}" \
      | docker build -q -t "hobbycenter-${part##*:}:home" - >/dev/null
  done
}

# Borra las imágenes de la versión anterior, que ya no usa nadie
clean_images() {
  local id current
  current=$(docker images -q hobbycenter-backend:home; docker images -q hobbycenter-web:home)
  for id in ${OLD_IMAGES:-}; do
    [[ $current == *"$id"* ]] || docker rmi "$id" >/dev/null 2>&1 || true
  done
  git -C "$REPO" rev-parse --short "$REF" > "$DIR/version"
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

# Abierto a internet (Tailscale Funnel, ADR-144) o solo a tu red, según PUBLIC_ACCESS
serve() {
  local mode=serve
  [ "$(setting PUBLIC_ACCESS)" != on ] || mode=funnel
  # La primera vez, Tailscale puede enseñar un enlace para activarlo en tu red
  "$TS" "$mode" --bg --https=443 "http://127.0.0.1:$PORT"
}

unserve() {
  "$TS" funnel --https=443 off >/dev/null 2>&1 || true
  "$TS" serve --https=443 off >/dev/null 2>&1 || true
}

backup() {
  compose exec -T backup-db sh /home-backup.sh db-now
  compose exec -T backup-files sh /home-backup.sh files-now
  echo "Copias en $(setting BACKUP_DIR)"
}

# Quedan las de los últimos 3 días con copia. Nunca al restaurar: borraría la que se ha elegido
prune_backups() { compose exec -T backup-db sh /home-backup.sh prune; }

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
    clean_images
    serve
    cat <<FIN

Listo:
  · Web (en cualquier equipo con tu Tailscale): https://$HOST
  · Correos que envía HobbyCenter:              http://localhost:$MAILBOX_PORT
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
    # Para que las copias automáticas usen el script nuevo
    compose restart backup-db backup-files
    prune_backups
    clean_images
    echo "Actualizado."
    ;;
  app)
    need_install
    find_gh
    build_app
    ;;
  push)
    need_docker; need_install; find_gh
    "$GH" auth status >/dev/null 2>&1 || fail "Entra en GitHub antes: gh auth login"
    cat <<FIN
Avisos de la app Android. Hacen falta dos ficheros de tu proyecto de Firebase (es gratis):
  https://console.firebase.google.com
  1. Crea un proyecto y añade una app Android con el paquete  app.hobbycenter
     Descarga google-services.json
  2. Configuración del proyecto > Cuentas de servicio > Generar nueva clave privada
     Descarga otro .json. Es una clave: no se la mandes a nadie.

FIN
    ask_json "google-services.json" '"mobilesdk_app_id"'
    SERVICES=$FOUND
    grep -qE '"package_name" *: *"app\.hobbycenter"' "$SERVICES" \
      || fail "Ese google-services.json es de otra app: el paquete tiene que ser app.hobbycenter"
    ask_json "Clave privada" '"type" *: *"service_account"'
    ACCOUNT=$FOUND
    grep -q 'BEGIN PRIVATE KEY' "$ACCOUNT" || fail "A ese fichero le falta la clave privada"
    [ "$(json_field project_id "$SERVICES")" = "$(json_field project_id "$ACCOUNT")" ] \
      || fail "Los dos ficheros son de proyectos de Firebase distintos"
    ( cd "$REPO"; "$GH" secret set ANDROID_GOOGLE_SERVICES_JSON < "$SERVICES" )
    set_setting FCM_SERVICE_ACCOUNT "$(base64 < "$ACCOUNT" | tr -d '\r\n')"
    up
    build_app
    cat <<FIN
Ya instalada, ábrela y acepta los avisos.
Para comprobarlo, en la app: Ajustes > Notificaciones > Enviarme un aviso de prueba.
La clave ya está guardada en el servidor: puedes borrar $(basename "$ACCOUNT") de Descargas.
FIN
    ;;
  google)
    need_docker; need_install
    CALLBACK="https://$(setting SITE_ADDRESS)/api/v1/auth/oauth/google/callback"
    cat <<FIN
Entrar con Google. Hace falta un «cliente de OAuth» (es gratis; vale el proyecto de Firebase):
  1. https://console.cloud.google.com/auth/overview   Elige tu proyecto y pulsa Comenzar:
     nombre HobbyCenter, tu email, público «Usuarios externos».
  2. En «Público», pulsa Publicar la aplicación (si no, solo entran los usuarios de prueba que añadas).
  3. En «Clientes» > Crear cliente > Aplicación web. En «URIs de redireccionamiento autorizados», esta:
       $CALLBACK
  4. Crear, y Descargar JSON. Lleva una clave: no se lo mandes a nadie.

FIN
    ask_json "Cliente de OAuth" '"client_secret" *: *"'
    CLIENT=$FOUND
    grep -qE '^ *\{ *"web" *:|^ *"web" *:' "$CLIENT" || fail "Ese cliente no es del tipo «Aplicación web»: crea otro"
    grep -qF "\"$CALLBACK\"" "$CLIENT" \
      || fail "Al cliente le falta esta URI de redireccionamiento. Añádela, guarda y vuelve a descargar el JSON:
  $CALLBACK"
    set_setting GOOGLE_CLIENT_ID "$(json_field client_id "$CLIENT")"
    set_setting GOOGLE_CLIENT_SECRET "$(json_field client_secret "$CLIENT")"
    up
    cat <<FIN
Listo. En la pantalla de entrar sale el botón de Google; para una cuenta que ya tienes:
Ajustes > Cuenta > Vincular. Google puede tardar unos minutos en aceptar un cliente nuevo.
Ya está guardado en el servidor: puedes borrar $(basename "$CLIENT") de Descargas.
FIN
    ;;
  start) need_docker; need_install; up; serve ;;
  stop)
    need_docker; need_install
    unserve
    compose stop
    ;;
  status)
    need_docker; need_install
    SITE=$(setting SITE_ADDRESS)
    COPIES=$(setting BACKUP_DIR)
    if curl -fs --max-time 15 -o /dev/null "https://$SITE/actuator/health"; then
      echo "FUNCIONA   https://$SITE"
    elif curl -fs --max-time 5 -o /dev/null "http://127.0.0.1:$PORT/actuator/health"; then
      echo "A MEDIAS   HobbyCenter funciona, pero no se llega por Tailscale. Comprueba que está conectado y arranca de nuevo."
    else
      echo "PARADO     HobbyCenter no responde"
    fi
    echo
    compose ps -a --format 'table {{.Service}}\t{{.Status}}'
    echo
    git -C "$REPO" fetch -q origin main 2>/dev/null || true
    INSTALLED=$(cat "$DIR/version" 2>/dev/null || echo desconocida)
    LATEST=$(git -C "$REPO" rev-parse --short "$REF")
    if [ "$INSTALLED" = "$LATEST" ]; then echo "Versión:       $INSTALLED (la última)"
    else echo "Versión:       $INSTALLED · hay otra disponible: $LATEST"; fi
    LAST=$(ls -1t "$COPIES"/*.sql.gz 2>/dev/null | head -1 || true)
    if [ -z "$LAST" ]; then echo "Última copia:  NINGUNA"
    else echo "Última copia:  $(basename "$LAST") (hace $(( ($(date +%s) - $(date -r "$LAST" +%s)) / 3600 )) h)"; fi
    echo "Acceso:        $([ "$(setting PUBLIC_ACCESS)" = on ] && echo "desde internet, con cuenta" || echo "solo con Tailscale")"
    echo "Copias en:     $COPIES ($(du -sh "$COPIES" 2>/dev/null | cut -f1))"
    echo "Disco libre:   $(df -h "$DIR" | awk 'NR==2 {print $4}') donde están los datos · $(df -h "$COPIES" | awk 'NR==2 {print $4}') donde están las copias"
    echo "Errores 24 h:  $(compose logs --since 24h --no-log-prefix backend 2>/dev/null | grep -c ' ERROR ' || true)"
    echo "Correos:       $([ -n "$(setting SMTP_HOST)" ] && echo "se envían con $(setting SMTP_HOST)" || echo "se quedan en el buzón http://localhost:$MAILBOX_PORT")"
    ;;
  logs)
    need_docker; need_install
    echo "Registro en directo. Para salir: Ctrl+C (el servidor sigue funcionando)."
    compose logs -f --tail 100 backend web
    ;;
  errors)
    need_docker; need_install
    echo "Errores y avisos de las últimas 24 horas (los más recientes, al final):"
    compose logs --since 24h --no-log-prefix backend 2>/dev/null | grep -E ' (ERROR|WARN) ' | cut -c1-400 | tail -60 \
      || echo "Ninguno."
    ;;
  usage)
    need_docker; need_install
    echo "Consumo en tiempo real. Para salir: Ctrl+C (el servidor sigue funcionando)."
    # shellcheck disable=SC2046
    docker stats --format 'table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.NetIO}}\t{{.BlockIO}}' $(compose ps --format '{{.Name}}')
    ;;
  open) need_install; open_url "https://$(setting SITE_ADDRESS)" ;;
  mailbox) open_url "http://localhost:$MAILBOX_PORT" ;;
  backup-dir)
    need_docker; need_install
    TARGET=${2:-}
    [ -n "$TARGET" ] || read -r -p "Carpeta para las copias (por ejemplo E:\\Copias HobbyCenter): " TARGET
    [ -n "$TARGET" ] || fail "Cancelado: no se ha cambiado nada"
    command -v cygpath >/dev/null && TARGET=$(cygpath -m "$TARGET")
    mkdir -p "$TARGET" || fail "No se puede crear $TARGET"
    CURRENT=$(setting BACKUP_DIR)
    [ "$TARGET" != "$CURRENT" ] || fail "Las copias ya se guardan ahí"
    echo "Copiando las que ya hay…"
    cp -rnp "$CURRENT/." "$TARGET/"
    set_setting BACKUP_DIR "$TARGET"
    up
    backup
    echo "Las anteriores siguen también en $CURRENT"
    ;;
  mail)
    need_docker; need_install
    cat <<FIN
HobbyCenter enviará sus correos (verificar la cuenta, cambiar la contraseña…) desde una cuenta tuya.
Con Gmail hace falta una «contraseña de aplicación», no la normal:
  https://myaccount.google.com/apppasswords  (pide tener la verificación en dos pasos)
Deja el email vacío para volver al buzón de este ordenador.
FIN
    read -r -p "Email desde el que se envía: " MAIL
    if [ -z "$MAIL" ]; then
      for k in SMTP_HOST SMTP_PORT SMTP_USERNAME SMTP_PASSWORD SMTP_STARTTLS SMTP_FROM; do set_setting $k ""; done
    else
      [[ $MAIL =~ ^[^[:space:]@]+@[^[:space:]@]+$ ]] || fail "Ese email no es válido"
      read -r -p "Servidor de correo [smtp.gmail.com]: " SERVER
      read -r -s -p "Contraseña de aplicación (no se ve al escribirla): " SECRET; echo
      SECRET=${SECRET// /}   # Google la enseña en grupos de cuatro letras
      [[ $SECRET =~ ^[A-Za-z0-9._~+=/@%^*!-]+$ ]] || fail "Contraseña vacía o con caracteres no admitidos (comillas, \$ o #)"
      set_setting SMTP_HOST "${SERVER:-smtp.gmail.com}"
      set_setting SMTP_PORT 587
      set_setting SMTP_USERNAME "$MAIL"
      set_setting SMTP_PASSWORD "$SECRET"
      set_setting SMTP_STARTTLS true
      set_setting SMTP_FROM "HobbyCenter <$MAIL>"
    fi
    up
    echo "Hecho. Para comprobarlo: Administración › Puesta en marcha › Enviar correo de prueba."
    ;;
  public)
    need_docker; need_install
    MODE=${2:-}
    if [ -z "$MODE" ]; then
      cat <<FIN
Acceso por internet: $([ "$(setting PUBLIC_ACCESS)" = on ] && echo ACTIVADO || echo desactivado)

Activado, cualquiera con la dirección llega a la pantalla de entrar, sin instalar Tailscale:
  https://$(setting SITE_ADDRESS)
Dentro solo se ve algo con una cuenta. Cuando tus amigos tengan la suya, cierra el registro en
Administración > Ajustes del sistema > registration.open.

FIN
      read -r -p "Escribe «si» para activarlo o «no» para dejarlo solo con Tailscale: " MODE
    fi
    case "$MODE" in
      si|sí|SI|Si|on) MODE=on ;;
      no|NO|No|off) MODE=off ;;
      *) fail "Cancelado: no se ha cambiado nada" ;;
    esac
    BEFORE=$(setting PUBLIC_ACCESS)
    set_setting PUBLIC_ACCESS "$MODE"
    unserve
    # Si Tailscale no lo permite (falta activarlo en la consola), todo queda como estaba
    if ! serve; then
      set_setting PUBLIC_ACCESS "$BEFORE"
      unserve
      serve || true
      fail "Tailscale no lo ha activado. Si arriba hay un enlace, ábrelo, acepta y repite."
    fi
    if [ "$MODE" = on ]; then
      echo "Abierto a internet. La primera vez puede tardar unos 10 minutos en verse desde fuera."
    else
      echo "Cerrado: solo se entra con Tailscale."
    fi
    ;;
  backup) need_docker; need_install; backup; prune_backups ;;
  restore)
    need_docker; need_install
    FILE=${2:-}
    if [ -z "$FILE" ]; then
      mapfile -t FILES < <(ls -1t "$(setting BACKUP_DIR)"/*.sql.gz 2>/dev/null)
      [ ${#FILES[@]} -gt 0 ] || fail "No hay ninguna copia"
      for i in "${!FILES[@]}"; do echo "  $((i + 1))) $(basename "${FILES[$i]}")   $(du -h "${FILES[$i]}" | cut -f1)"; done
      read -r -p "Número de la copia que quieres recuperar: " N
      [[ $N =~ ^[0-9]+$ ]] && [ "$N" -ge 1 ] && [ "$N" -le ${#FILES[@]} ] || fail "Cancelado: no se ha cambiado nada"
      FILE=${FILES[$((N - 1))]}
    fi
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
  *) sed -n '2,19p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
