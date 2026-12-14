#!/usr/bin/env bash
# Prueba de red ANTES de desplegar el portal. Lanza una instancia EC2 desechable en Floci y comprueba:
#   1. que la instancia queda viva después de su user data,
#   2. que no publica puertos hacia internet,
#   3. que, conectada a la red del stack, llega a orders-service:8083,
#   4. que tiene salida a internet para instalar Node (nodejs.org y registry.npmjs.org).
# No toca el stack ni deja nada creado (termina la instancia al final, salvo con --keep).
# Uso, en el VPS desde la raíz del repo:  bash apps/support-portal/deploy/floci-ec2/probe.sh [--keep]
set -euo pipefail
cd "$(dirname "$0")"
. ./common.sh

KEEP=false
[ "${1:-}" = "--keep" ] && KEEP=true

require_tools
log "lanzando instancia de prueba ($PORTAL_AMI)"
ID="$(awsf ec2 run-instances --image-id "$PORTAL_AMI" --instance-type "$PORTAL_INSTANCE_TYPE" --count 1 \
  --user-data '#!/bin/bash
echo "user-data ok" > /tmp/flashdrop-probe' \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=flashdrop-support-probe}]' \
  --query 'Instances[0].InstanceId')"
log "instancia $ID"
cleanup() {
  if [ "$KEEP" = false ]; then
    awsf ec2 terminate-instances --instance-ids "$ID" >/dev/null 2>&1 && log "instancia $ID terminada" || true
  else
    log "se deja la instancia $ID (--keep)"
  fi
}
trap cleanup EXIT

wait_running "$ID"
C="$(container_of "$ID")"
log "contenedor $C"

ok=0; bad=0
check() { if "$@"; then ok=$((ok+1)); else bad=$((bad+1)); fi; }

log "1) user data (Floci lo ejecuta después de preparar SSH; se espera hasta 3 min)"
marked=false
for i in $(seq 1 18); do
  if docker exec "$C" test -f /tmp/flashdrop-probe 2>/dev/null; then marked=true; break; fi
  sleep 10
done
running="$(docker inspect -f '{{.State.Running}}' "$C")"
log "   contenedor vivo: $running · user data copiado: $(docker exec "$C" test -f /var/lib/user-data.sh && echo sí || echo no) · ejecutado: $marked ($((i * 10)) s)"
check [ "$running" = "true" ]
if [ "$marked" = true ]; then ok=$((ok+1)); else
  log "   (no es bloqueante: deploy.sh ejecuta el bootstrap si el user data no termina)"
  docker logs --tail 20 "$C" 2>&1 | sed 's/^/   log: /'
fi

log "2) puertos publicados"
# En la prueba se exige también que el SSH no quede publicado... salvo que ya esté cerrado en el firewall.
if ! STRICT_PORTS=true check_no_public_ports "$C"; then
  log "   Docker se salta UFW: si la regla DOCKER-USER del README ya está aplicada, este aviso se puede ignorar."
  bad=$((bad+1))
fi

log "3) red hacia orders-service"
connect_stack_network "$C"
http_probe='exec 3<>/dev/tcp/orders-service/8083 && printf "GET /actuator/health HTTP/1.0\r\nHost: orders-service\r\n\r\n" >&3 && head -n1 <&3'
if answer="$(docker exec "$C" timeout 10 bash -c "$http_probe" 2>&1)"; then
  log "   orders-service respondió: $answer"
  ok=$((ok+1))
else
  log "   NO llega a orders-service:8083 ($answer)"
  bad=$((bad+1))
fi

log "4) salida a internet (para instalar Node y dependencias)"
for target in nodejs.org registry.npmjs.org; do
  if docker exec "$C" timeout 10 bash -c "exec 3<>/dev/tcp/$target/443" 2>/dev/null; then
    log "   $target:443 OK"; ok=$((ok+1))
  else
    log "   $target:443 SIN acceso"; bad=$((bad+1))
  fi
done

log "redes del contenedor: $(docker inspect -f '{{range $k, $v := .NetworkSettings.Networks}}{{$k}}={{$v.IPAddress}} {{end}}' "$C")"
log "resultado: $ok comprobaciones OK, $bad con problemas"
[ "$bad" -eq 0 ] || exit 1
