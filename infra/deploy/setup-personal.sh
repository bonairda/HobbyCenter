#!/usr/bin/env bash
# Prepara un VPS Ubuntu recién creado como servidor personal de HobbyCenter (ADR-118).
# Lo ejecuta personal-server.sh por SSH, como root, con los ficheros ya en /opt/hobbycenter.
# Se puede repetir: no cambia las claves de un .env que ya existe.
#   SITE_ADDRESS=… ADMIN_EMAIL=… GHCR_OWNER=… DEPLOY_PUBLIC_KEY=… ./setup-personal.sh
set -euo pipefail
: "${SITE_ADDRESS:?}" "${ADMIN_EMAIL:?}" "${GHCR_OWNER:?}" "${DEPLOY_PUBLIC_KEY:?}"
DIR=/opt/hobbycenter
export DEBIAN_FRONTEND=noninteractive

echo "· Sistema, cortafuegos y actualizaciones de seguridad"
apt-get -qq update
apt-get -qq install -y curl openssl ufw unattended-upgrades cron >/dev/null
ufw allow 22/tcp >/dev/null && ufw allow 80/tcp >/dev/null && ufw allow 443 >/dev/null
ufw --force enable >/dev/null
systemctl enable --now unattended-upgrades cron >/dev/null 2>&1

if [ ! -f /swapfile ]; then
  echo "· Memoria de intercambio (2 GB)"
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

command -v docker >/dev/null || { echo "· Docker"; curl -fsSL https://get.docker.com | sh >/dev/null 2>&1; }

echo "· Usuario deploy"
id deploy >/dev/null 2>&1 || useradd --create-home --shell /bin/bash deploy
usermod -aG docker deploy
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
touch /home/deploy/.ssh/authorized_keys
grep -qxF "$DEPLOY_PUBLIC_KEY" /home/deploy/.ssh/authorized_keys \
  || echo "$DEPLOY_PUBLIC_KEY" >> /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys

cd "$DIR"
if [ ! -f .env ]; then
  echo "· Claves nuevas en .env"
  ./personal-env.sh > .env.new
  mv .env.new .env
else
  echo "· Se conserva el .env que ya había"
fi
./personal-env.sh --s3 > s3.json
chmod +x backup.sh
mkdir -p backups
chown -R deploy:deploy "$DIR"
chmod 600 .env
# SeaweedFS lee su configuración dentro del contenedor con otro usuario
chmod 644 s3.json

echo "· Copia diaria de la base de datos (03:15 UTC)"
echo "15 3 * * * cd $DIR && ./backup.sh >> backups/backup.log 2>&1" | crontab -u deploy -
echo "Servidor preparado para https://$SITE_ADDRESS"
