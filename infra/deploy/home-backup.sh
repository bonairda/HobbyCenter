#!/bin/sh
# Copias del servidor en casa (ADR-119), dentro de los contenedores backup-db y backup-files.
#   db | files        repite: una copia de la base de datos al día; ficheros nuevos, cada hora
#   db-now | files-now   una copia ahora mismo
#   prune                borra las antiguas: quedan las de los últimos KEEP_DAYS días con copia
#   files-restore        devuelve los ficheros copiados al almacén
set -eu
set -o pipefail
KEEP_DAYS=3

db() { # $1: nombre de la copia
  # Con el error a mano: dentro de un `if`, `set -e` no corta y se guardaría una copia vacía
  if ! pg_dump --no-owner --clean --if-exists | gzip -9 > /backups/.parcial; then
    rm -f /backups/.parcial
    echo "No se ha podido copiar la base de datos"
    return 1
  fi
  mv /backups/.parcial "/backups/$1"
  echo "Copia de la base de datos: $1"
}

# Una copia por día (la última de cada uno) y solo de los KEEP_DAYS días más recientes: así varias
# copias seguidas, como las de antes de actualizar, no echan a las de otros días
prune() {
  cd /backups
  local kept="" days=0 file day
  for file in $(ls -1 hobbycenter-*.sql.gz 2>/dev/null | cut -c13-22 | sort -ru); do
    day=$file
    days=$((days + 1))
    [ "$days" -le "$KEEP_DAYS" ] || break
    kept="$kept $(ls -1t hobbycenter-"$day"*.sql.gz | head -1)"
  done
  for file in hobbycenter-*.sql.gz; do
    [ -f "$file" ] || continue
    case "$kept " in
      *" $file "*) ;;
      *) rm -f "$file"; echo "Copia antigua borrada: $file" ;;
    esac
  done
}

# Apunta en HobbyCenter de cuándo son las últimas copias: si se quedan atrás, avisa a la administración
# (ADR-252). Se mira el fichero, así cuenta también la de antes de actualizar
report() {
  local file
  file=$(ls -1t /backups/hobbycenter-*.sql.gz 2>/dev/null | head -1) || true
  [ -z "$file" ] || report_one DATABASE "$file"
  [ ! -f /backups/.ficheros ] || report_one FILES /backups/.ficheros
}

report_one() { # $1: qué copia; $2: fichero del que se mira la fecha
  psql -qX -v ON_ERROR_STOP=1 -c "INSERT INTO backup_runs AS b (kind, finished_at)
    VALUES ('$1', to_timestamp($(date -r "$2" +%s)))
    ON CONFLICT (kind) DO UPDATE SET finished_at = excluded.finished_at, late_checks = 0
    WHERE b.finished_at <> excluded.finished_at" \
    || echo "No se ha podido apuntar la copia en HobbyCenter"
}

files() {
  local buckets
  mkdir -p /backups/files
  # Solo añade: un fichero borrado en HobbyCenter sigue en la copia
  buckets=$(rclone lsd hc:) || return 1
  case "$buckets" in
    *hobbycenter-files*) rclone copy hc:hobbycenter-files /backups/files || return 1 ;;
  esac
  touch /backups/.ficheros
}

case "$1" in
  db-now) db "hobbycenter-$(date +%Y-%m-%d-%H%M%S).sql.gz" ;;
  prune) prune ;;
  files-now) files ;;
  files-restore)
    mkdir -p /backups/files
    rclone copy /backups/files hc:hobbycenter-files ;;
  db)
    while :; do
      today="hobbycenter-$(date +%Y-%m-%d)"
      # Vale cualquier copia de hoy, también la de antes de actualizar
      if ! ls /backups/"$today"*.sql.gz >/dev/null 2>&1 && db "$today.sql.gz"; then
        prune
      fi
      report
      # Recién arrancado, la base de datos puede no estar lista: se reintenta enseguida
      if ls /backups/"$today"*.sql.gz >/dev/null 2>&1; then sleep 600; else sleep 60; fi
    done ;;
  files)
    while :; do
      files || echo "No se han podido copiar los ficheros; se reintenta en una hora"
      sleep 3600
    done ;;
esac
