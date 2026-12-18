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
  pg_dump --no-owner --clean --if-exists | gzip -9 > /backups/.parcial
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

files() {
  mkdir -p /backups/files
  # Solo añade: un fichero borrado en HobbyCenter sigue en la copia
  if rclone lsd hc: 2>/dev/null | grep -q hobbycenter-files; then
    rclone copy hc:hobbycenter-files /backups/files
  fi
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
      sleep 600
    done ;;
  files)
    while :; do
      files || echo "No se han podido copiar los ficheros; se reintenta en una hora"
      sleep 3600
    done ;;
esac
