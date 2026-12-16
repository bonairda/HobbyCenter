#!/bin/sh
# Copias del servidor en casa (ADR-119), dentro de los contenedores backup-db y backup-files.
#   db | files        repite: una copia de la base de datos al día; ficheros nuevos, cada hora
#   db-now | files-now   una copia ahora mismo
#   files-restore        devuelve los ficheros copiados al almacén
set -eu
set -o pipefail

db() { # $1: nombre de la copia
  pg_dump --no-owner --clean --if-exists | gzip -9 > /backups/.parcial
  mv /backups/.parcial "/backups/$1"
  echo "Copia de la base de datos: $1"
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
  files-now) files ;;
  files-restore)
    mkdir -p /backups/files
    rclone copy /backups/files hc:hobbycenter-files ;;
  db)
    while :; do
      today="hobbycenter-$(date +%Y-%m-%d).sql.gz"
      if [ ! -f "/backups/$today" ] && db "$today"; then
        find /backups -maxdepth 1 -name 'hobbycenter-*.sql.gz' -mtime +14 -delete
      fi
      sleep 600
    done ;;
  files)
    while :; do
      files || echo "No se han podido copiar los ficheros; se reintenta en una hora"
      sleep 3600
    done ;;
esac
