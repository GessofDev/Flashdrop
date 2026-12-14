#!/bin/bash
# User data de la instancia EC2 del portal de soporte (Ubuntu 24.04 en Floci).
# Prepara Node y pnpm, un usuario sin privilegios y un supervisor que levanta el portal
# cuando deploy.sh deja una versión y el archivo de entorno. No contiene secretos: el user data
# se puede leer desde la API de EC2, por eso la clave interna llega aparte (deploy.sh).
set -euo pipefail

# Idempotente y con candado: Floci lo ejecuta al crear la instancia, y deploy.sh lo vuelve a
# ejecutar si no terminó a tiempo (Floci corre el user data recién después de preparar SSH).
exec 9>/var/lock/support-portal-bootstrap
flock 9
if [ -f /var/lib/support-portal/bootstrap-ok ]; then
  echo "bootstrap ya hecho"
  exit 0
fi

NODE_VERSION="24.22.3"
PNPM_VERSION="10.33.0"
APP=/opt/support-portal

export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q --no-install-recommends ca-certificates curl xz-utils procps

case "$(uname -m)" in
  x86_64) NODE_ARCH=x64 ;;
  aarch64) NODE_ARCH=arm64 ;;
  *) echo "arquitectura no soportada: $(uname -m)" >&2; exit 1 ;;
esac
NODE_TAR="node-v${NODE_VERSION}-linux-${NODE_ARCH}.tar.xz"
if [ "$(node -v 2>/dev/null || true)" != "v${NODE_VERSION}" ]; then
  cd /tmp
  curl -fsSLO "https://nodejs.org/dist/v${NODE_VERSION}/${NODE_TAR}"
  curl -fsSLO "https://nodejs.org/dist/v${NODE_VERSION}/SHASUMS256.txt"
  grep " ${NODE_TAR}\$" SHASUMS256.txt | sha256sum -c -
  tar -xJf "$NODE_TAR" -C /usr/local --strip-components=1 --no-same-owner
  rm -f "$NODE_TAR" SHASUMS256.txt
fi
# pnpm queda en una carpeta compartida para que el usuario portal use la misma versión.
export COREPACK_HOME=/usr/local/share/corepack
install -d -m 755 "$COREPACK_HOME"
corepack enable
COREPACK_ENABLE_DOWNLOAD_PROMPT=0 corepack prepare "pnpm@${PNPM_VERSION}" --activate

id portal >/dev/null 2>&1 || useradd --system --create-home --shell /usr/sbin/nologin portal
install -d -o portal -g portal -m 750 "$APP" "$APP/releases" "$APP/incoming" /var/lib/support-portal /var/log/support-portal
install -d -o root -g root -m 755 "$APP/bin"

# Activa una versión: la descomprime, instala dependencias, compila y reinicia el proceso.
cat > "$APP/bin/activate.sh" <<'ACTIVATE'
#!/bin/bash
set -euo pipefail
APP=/opt/support-portal
RELEASE="$1"
TARGET="$APP/releases/$RELEASE"
test -f "$APP/incoming/release.tgz" || { echo "falta $APP/incoming/release.tgz" >&2; exit 1; }
rm -rf "$TARGET"
install -d -o portal -g portal "$TARGET"
tar -xzf "$APP/incoming/release.tgz" -C "$TARGET" --no-same-owner
chown -R portal:portal "$TARGET"
cd "$TARGET/apps/support-portal"
runuser -u portal -- env COREPACK_HOME=/usr/local/share/corepack COREPACK_ENABLE_DOWNLOAD_PROMPT=0 HOME=/home/portal pnpm install --frozen-lockfile
runuser -u portal -- env COREPACK_HOME=/usr/local/share/corepack COREPACK_ENABLE_DOWNLOAD_PROMPT=0 HOME=/home/portal pnpm build
ln -sfn "$TARGET" "$APP/current"
# Deja solo las 3 versiones más recientes.
ls -1dt "$APP"/releases/* | tail -n +4 | xargs -r rm -rf
pkill -u portal -f "server/index.ts" || true
echo "versión $RELEASE activa"
ACTIVATE

# Supervisor: mantiene el portal corriendo y lo relanza si termina o se activa otra versión.
cat > "$APP/bin/run.sh" <<'RUN'
#!/bin/bash
APP=/opt/support-portal
while true; do
  if [ -d "$APP/current/apps/support-portal/dist" ] && [ -f /etc/support-portal.env ]; then
    cd "$APP/current/apps/support-portal"
    runuser -u portal -- bash -c 'set -a; . /etc/support-portal.env; set +a; exec node server/index.ts --production' \
      >> /var/log/support-portal/portal.log 2>&1
    echo "$(date -Is) el portal terminó; se relanza en 3 s" >> /var/log/support-portal/portal.log
    sleep 3
  else
    sleep 5
  fi
done
RUN
chmod 755 "$APP/bin/activate.sh" "$APP/bin/run.sh"

chmod -R a+rX "$COREPACK_HOME"
pgrep -f "$APP/bin/run.sh" >/dev/null || { nohup "$APP/bin/run.sh" >/dev/null 2>&1 & }
echo "bootstrap listo" > /var/lib/support-portal/bootstrap-ok
