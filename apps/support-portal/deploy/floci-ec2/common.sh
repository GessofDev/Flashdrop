#!/usr/bin/env bash
# Funciones compartidas por probe.sh y deploy.sh. Se ejecutan en el VPS, junto a Floci.

FLOCI_ENDPOINT="${FLOCI_ENDPOINT:-http://127.0.0.1:4566}"
AWS_REGION="${AWS_REGION:-us-east-1}"
# Floci no valida credenciales; estos valores son los de su documentación, no secretos.
export AWS_ACCESS_KEY_ID="${AWS_ACCESS_KEY_ID:-test}"
export AWS_SECRET_ACCESS_KEY="${AWS_SECRET_ACCESS_KEY:-test}"
# Red Docker del stack (proyecto compose "flashdrop", red "stack"): da el DNS orders-service.
STACK_NETWORK="${STACK_NETWORK:-flashdrop_stack}"
# El alias ami-ubuntu2404 de Floci es arm64; el VPS es x86_64.
PORTAL_AMI="${PORTAL_AMI:-ami-ubuntu2404-amd64}"
PORTAL_INSTANCE_TYPE="${PORTAL_INSTANCE_TYPE:-t3.small}"
PORTAL_PORT="${PORTAL_PORT:-3000}"

log() { printf '[%s] %s\n' "$(date +%H:%M:%S)" "$*"; }
fail() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

awsf() { aws --endpoint-url "$FLOCI_ENDPOINT" --region "$AWS_REGION" --output text "$@"; }

require_tools() {
  local tool
  for tool in aws docker git; do
    command -v "$tool" >/dev/null 2>&1 || fail "falta '$tool' en este equipo"
  done
  docker info >/dev/null 2>&1 || fail "no hay acceso a Docker (¿usuario en el grupo docker?)"
  awsf ec2 describe-regions >/dev/null 2>&1 || fail "Floci no responde en $FLOCI_ENDPOINT"
}

wait_running() {
  local id="$1" state="" i
  for i in $(seq 1 60); do
    state="$(awsf ec2 describe-instances --instance-ids "$id" --query 'Reservations[0].Instances[0].State.Name')"
    [ "$state" = "running" ] && return 0
    sleep 2
  done
  fail "la instancia $id no llegó a running (último estado: $state)"
}

# Floci no documenta el nombre del contenedor; se busca el que menciona el id de la instancia.
container_of() {
  local id="$1" name
  name="$(docker ps -a --format '{{.Names}}' | grep -F -- "$id" | grep -v -i socat | head -n1 || true)"
  if [ -z "$name" ]; then
    name="$(docker ps -a --format '{{.ID}} {{.Labels}}' | grep -F -- "$id" | grep -v -i socat | awk '{print $1}' | head -n1 || true)"
  fi
  [ -n "$name" ] || fail "no encontré el contenedor de la instancia $id (revisa 'docker ps -a')"
  printf '%s' "$name"
}

connect_stack_network() {
  local container="$1"
  docker network inspect "$STACK_NETWORK" >/dev/null 2>&1 || fail "no existe la red Docker $STACK_NETWORK"
  if docker inspect -f '{{json .NetworkSettings.Networks}}' "$container" | grep -q "\"$STACK_NETWORK\""; then
    log "el contenedor ya está en $STACK_NETWORK"
  else
    docker network connect "$STACK_NETWORK" "$container"
    log "contenedor conectado a $STACK_NETWORK"
  fi
}

# Puertos publicados en el host. Con Docker, un puerto en 0.0.0.0 se salta UFW.
# Floci siempre publica el SSH (22 -> 2200-2299); ese se cierra con la regla DOCKER-USER del README.
# Cualquier otro puerto publicado hacia afuera significa una regla de ingreso CIDR: eso no debe existir.
check_no_public_ports() {
  local container="$1" ports public app
  ports="$(docker port "$container" 2>/dev/null || true)"
  public="$(printf '%s\n' "$ports" | grep -E '0\.0\.0\.0:|\[::\]:' || true)"
  app="$(printf '%s\n' "$public" | grep -v '^22/tcp' | grep -v '^$' || true)"
  if [ -n "$app" ]; then
    printf '%s\n' "$app" >&2
    printf 'ERROR: la instancia publica puertos de aplicación hacia afuera; revisa su security group\n' >&2
    return 1
  fi
  if [ -n "$public" ]; then
    log "aviso: Floci publica el SSH en $(printf '%s' "$public" | head -n1 | sed 's/.*-> //'); debe estar cerrado con la regla DOCKER-USER (README §0)"
    [ "${STRICT_PORTS:-false}" = true ] && return 1
  else
    log "sin puertos publicados en el host"
  fi
  return 0
}

container_ip() {
  docker inspect -f "{{(index .NetworkSettings.Networks \"$STACK_NETWORK\").IPAddress}}" "$1"
}
