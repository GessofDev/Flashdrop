#!/usr/bin/env bash
# Crea o actualiza el portal de soporte en una instancia EC2 de Floci.
# Se ejecuta en el VPS, desde la raíz del repo ya actualizado (git pull), con acceso a Docker y Floci:
#   bash apps/support-portal/deploy/floci-ec2/deploy.sh
# Pasos: busca la instancia (tag Name=flashdrop-support-portal) o la crea con user-data.sh,
# la conecta a la red del stack, respalda la base SQLite, copia la versión del commit actual y el
# archivo de entorno, activa la versión y comprueba que responde.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(git -C "$HERE" rev-parse --show-toplevel)"
. "$HERE/common.sh"

NAME_TAG="${NAME_TAG:-flashdrop-support-portal}"
STACK_ENV="${STACK_ENV:-$REPO/gateway/docker/.env}"
BACKUP_DIR="${BACKUP_DIR:-$HOME/backups/support-portal}"
ALLOWED_HOSTS="${FLASHDROP_ALLOWED_HOSTS:-}"
# Publicación con HTTPS (nginx en el VPS delante del portal): FLASHDROP_COOKIE_SECURE=true y el dominio
# en FLASHDROP_ALLOWED_HOSTS. El proxy de confianza se detecta solo (puerta de enlace de la red del stack).
COOKIE_SECURE="${FLASHDROP_COOKIE_SECURE:-false}"
TRUSTED_PROXIES="${FLASHDROP_TRUSTED_PROXIES:-}"
# Perfiles que deben usar 2FA. Por defecto todos ("*"); "admin,supervision" = solo esos; vacío (FLASHDROP_TOTP_ROLES=) = ninguno.
TOTP_ROLES="${FLASHDROP_TOTP_ROLES-*}"
DB_PATH=/var/lib/support-portal/flashdrop.sqlite

require_tools
[ -f "$STACK_ENV" ] || fail "no encuentro $STACK_ENV (de ahí sale INTERNAL_API_KEY)"
[ -z "$(git -C "$REPO" status --porcelain -- apps/support-portal)" ] || fail "apps/support-portal tiene cambios sin commit; despliega solo commits"
RELEASE="$(git -C "$REPO" rev-parse --short HEAD)"

# 1. Instancia
ID="$(awsf ec2 describe-instances \
  --filters "Name=tag:Name,Values=$NAME_TAG" "Name=instance-state-name,Values=pending,running,stopped" \
  --query 'Reservations[].Instances[].InstanceId' | awk '{print $1}')"
if [ -z "$ID" ] || [ "$ID" = "None" ]; then
  log "creando la instancia $NAME_TAG ($PORTAL_AMI, $PORTAL_INSTANCE_TYPE)"
  # Sin --key-name ni reglas de ingreso: nada queda publicado hacia afuera.
  ID="$(awsf ec2 run-instances --image-id "$PORTAL_AMI" --instance-type "$PORTAL_INSTANCE_TYPE" --count 1 \
    --user-data "file://$HERE/user-data.sh" \
    --tag-specifications "ResourceType=instance,Tags=[{Key=Name,Value=$NAME_TAG}]" \
    --query 'Instances[0].InstanceId')"
  NEW=true
else
  NEW=false
  state="$(awsf ec2 describe-instances --instance-ids "$ID" --query 'Reservations[0].Instances[0].State.Name')"
  [ "$state" = "stopped" ] && { log "iniciando $ID"; awsf ec2 start-instances --instance-ids "$ID" >/dev/null; }
fi
wait_running "$ID"
C="$(container_of "$ID")"
log "instancia $ID, contenedor $C"
check_no_public_ports "$C" || fail "corrige los puertos publicados antes de desplegar"

# 2. Bootstrap (Node, pnpm, usuario portal). Floci ejecuta el user data después de preparar SSH,
#    lo que puede tardar; si no terminó en 3 min se ejecuta aquí (el script tiene candado y es idempotente).
for i in $(seq 1 18); do
  docker exec "$C" test -f /var/lib/support-portal/bootstrap-ok 2>/dev/null && break
  [ "$i" -eq 1 ] && log "esperando el bootstrap de la instancia…"
  sleep 10
done
if ! docker exec "$C" test -f /var/lib/support-portal/bootstrap-ok 2>/dev/null; then
  log "el user data no terminó; ejecutando el bootstrap directamente"
  docker cp "$HERE/user-data.sh" "$C:/root/support-portal-bootstrap.sh"
  docker exec "$C" bash /root/support-portal-bootstrap.sh
fi
docker exec "$C" test -f /var/lib/support-portal/bootstrap-ok || fail "el bootstrap falló; revisa: docker logs $C"

# Floci publica el puerto 22 de la instancia en 0.0.0.0:22xx. Mientras nada escuche ahí, ese puerto
# no lleva a ningún lado; si apareciera un sshd, quedaría expuesto a internet (salvo la regla DOCKER-USER).
if [ "${ALLOW_SSH:-false}" != true ] && docker exec "$C" timeout 3 bash -c 'exec 3<>/dev/tcp/127.0.0.1/22' 2>/dev/null; then
  fail "hay un servicio escuchando en el puerto 22 de la instancia y Floci lo publica hacia afuera; detenlo o aplica la regla DOCKER-USER (README §0) y vuelve a correr con ALLOW_SSH=true"
fi

# 3. Red del stack (orders-service:8083)
connect_stack_network "$C"
if [ "$COOKIE_SECURE" = true ] && [ -z "$TRUSTED_PROXIES" ]; then
  # nginx corre en el host: sus conexiones al portal salen desde la puerta de enlace de esta red.
  TRUSTED_PROXIES="$(docker network inspect -f '{{range .IPAM.Config}}{{.Gateway}} {{end}}' "$STACK_NETWORK" | awk '{print $1}')"
  [ -n "$TRUSTED_PROXIES" ] || fail "no pude detectar la puerta de enlace de $STACK_NETWORK; define FLASHDROP_TRUSTED_PROXIES"
  log "proxy de confianza (nginx en el host): $TRUSTED_PROXIES"
fi

# 4. Respaldo de la base antes de tocar nada (VACUUM INTO deja una copia consistente)
if docker exec "$C" test -f "$DB_PATH"; then
  mkdir -p "$BACKUP_DIR"
  stamp="$(date +%Y%m%d-%H%M%S)"
  docker exec -u portal "$C" node -e '
    const { DatabaseSync } = require("node:sqlite");
    const fs = require("node:fs");
    const out = "/var/lib/support-portal/backup.sqlite";
    fs.rmSync(out, { force: true });
    new DatabaseSync(process.argv[1]).exec("VACUUM INTO \x27" + out + "\x27");
  ' "$DB_PATH"
  docker cp "$C:/var/lib/support-portal/backup.sqlite" "$BACKUP_DIR/flashdrop-$stamp.sqlite"
  docker exec "$C" rm -f /var/lib/support-portal/backup.sqlite
  chmod 600 "$BACKUP_DIR/flashdrop-$stamp.sqlite"
  log "respaldo en $BACKUP_DIR/flashdrop-$stamp.sqlite"
fi

# 5. Versión: solo apps/support-portal del commit actual
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git -C "$REPO" archive --format=tar.gz -o "$tmp/release.tgz" HEAD apps/support-portal
docker cp "$tmp/release.tgz" "$C:/opt/support-portal/incoming/release.tgz"

# 6. Entorno. La clave se lee del .env del stack sin mostrarla y se copia con permisos 600.
key="$(grep -E '^INTERNAL_API_KEY=' "$STACK_ENV" | tail -n1 | cut -d= -f2- | tr -d '\r' | sed -e 's/^"//' -e 's/"$//')"
[ -n "$key" ] || fail "INTERNAL_API_KEY está vacía en $STACK_ENV"
umask 077
# run.sh hace "source" de este archivo: cada valor va escapado con %q para que espacios o símbolos
# (p. ej. "admin, supervision") no se interpreten como comandos ni dejen la variable vacía.
env_line() { printf '%s=%q\n' "$1" "$2"; }
{
  env_line NODE_ENV production
  env_line HOST 0.0.0.0
  env_line PORT "$PORTAL_PORT"
  env_line FLASHDROP_DB "$DB_PATH"
  env_line FLASHDROP_ORDERS_URL http://orders-service:8083
  env_line FLASHDROP_DELIVERY_URL http://delivery-service:8084
  env_line FLASHDROP_CATALOG_URL http://catalog-service:8082
  env_line FLASHDROP_INTERNAL_API_KEY "$key"
  env_line FLASHDROP_SYNC_MS 30000
  if [ -n "$ALLOWED_HOSTS" ]; then env_line FLASHDROP_ALLOWED_HOSTS "$ALLOWED_HOSTS"; fi
  env_line FLASHDROP_COOKIE_SECURE "$COOKIE_SECURE"
  if [ -n "$TRUSTED_PROXIES" ]; then env_line FLASHDROP_TRUSTED_PROXIES "$TRUSTED_PROXIES"; fi
  env_line FLASHDROP_TOTP_ROLES "$TOTP_ROLES"
} > "$tmp/support-portal.env"
unset key
docker cp "$tmp/support-portal.env" "$C:/etc/support-portal.env"
docker exec "$C" chown portal:portal /etc/support-portal.env
docker exec "$C" chmod 600 /etc/support-portal.env

# 7. Activar y asegurar que el supervisor corre (no sobrevive a un stop/start de la instancia)
log "activando la versión $RELEASE (instala dependencias y compila; tarda un par de minutos)"
docker exec "$C" /opt/support-portal/bin/activate.sh "$RELEASE"
docker exec "$C" pgrep -f /opt/support-portal/bin/run.sh >/dev/null || docker exec -d "$C" /opt/support-portal/bin/run.sh

# 8. Comprobar
health='exec 3<>/dev/tcp/127.0.0.1/'"$PORTAL_PORT"' && printf "GET /api/health HTTP/1.0\r\nHost: 127.0.0.1:'"$PORTAL_PORT"'\r\n\r\n" >&3 && head -n1 <&3'
for i in $(seq 1 30); do
  if line="$(docker exec "$C" timeout 5 bash -c "$health" 2>/dev/null)" && printf '%s' "$line" | grep -q ' 200'; then
    break
  fi
  [ "$i" -eq 30 ] && fail "el portal no respondió; revisa: docker exec $C tail -n 50 /var/log/support-portal/portal.log"
  sleep 2
done
log "el portal responde (versión $RELEASE)"
docker exec "$C" grep -h "Reportes de la app" /var/log/support-portal/portal.log | tail -n1 || true

IP="$(container_ip "$C")"
cat <<EOF

Listo. Para entrar desde tu equipo (túnel SSH al VPS):
  ssh -N -L $PORTAL_PORT:$IP:$PORTAL_PORT dev@<vps>
  y abre http://localhost:$PORTAL_PORT  (usa el mismo puerto local: el portal valida el Host)

Primera vez: el código para crear la cuenta de Administración está en el log de la instancia:
  docker exec $C grep -h "Código para crear" /var/log/support-portal/portal.log | tail -n1
EOF
