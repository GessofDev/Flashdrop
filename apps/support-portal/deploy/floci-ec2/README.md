# Despliegue del portal de soporte en EC2 de Floci

El portal corre en una instancia EC2 de Floci (un contenedor Ubuntu 24.04 que Floci crea a partir de la AMI `ami-ubuntu2404-amd64`; el alias `ami-ubuntu2404` es arm64 y no sirve en el VPS x86_64). No se publica ningún puerto hacia internet: la instancia no lleva regla de ingreso CIDR (Floci la publicaría con un `socat` en 0.0.0.0 y Docker se salta UFW) ni llave SSH. Los agentes entran por túnel SSH al VPS (o Tailscale).

```text
Agente ──ssh -L──> VPS ──> contenedor EC2 (portal :3000) ──red flashdrop_stack──> orders-service:8083
```

| Archivo | Qué hace |
| --- | --- |
| `probe.sh` | Prueba de red con una instancia desechable. **Correr antes del primer despliegue.** |
| `user-data.sh` | Bootstrap de la instancia: Node 24 (verificado con SHA-256), pnpm, usuario `portal` sin privilegios y supervisor del proceso. Sin secretos. |
| `deploy.sh` | Crea o actualiza: respalda la base, copia la versión del commit actual y el `.env`, activa y comprueba. |
| `common.sh` | Funciones compartidas. |

Todo se ejecuta **en el VPS**, desde la raíz del repo, con un usuario que tenga acceso a Docker y la AWS CLI.

## 0. Antes de empezar

- `INTERNAL_API_KEY` rotada en `gateway/docker/.env` (la anterior quedó expuesta el 10-11-2026). El portal la toma de ahí al desplegar.
- `main` actualizado en el VPS (`git pull`) con el conector del portal (#141) y este kit.
- orders-service con la V17 aplicada (la aplica su CD).
- **Cerrar hacia internet los puertos que publica Floci.** Floci publica el SSH de cada instancia en `0.0.0.0:2200-2299` aunque no lleve llave, y Docker se salta UFW. Se cierra en la cadena `DOCKER-USER` (lo aplica quien administra el VPS, con `sudo`); el tráfico local y el túnel SSH no se ven afectados:

  Las reglas se dejan en los archivos de UFW para que se carguen al arrancar. **No instalar `iptables-persistent`**: en Ubuntu desinstala UFW y deja el firewall sin filtrar. En `/etc/ufw/after.rules` y en `/etc/ufw/after6.rules` (respaldo antes con `sudo cp -a`), agregar estas líneas justo **antes del `COMMIT` final**:

  ```text
  :DOCKER-USER - [0:0]
  -A DOCKER-USER -i eth0 -p tcp -m conntrack --ctorigdstport 2200:2299 --ctdir ORIGINAL -j DROP
  -A DOCKER-USER -i eth0 -p tcp -m conntrack --ctorigdstport 30000:30999 --ctdir ORIGINAL -j DROP
  ```

  Y aplicar: `sudo ufw reload`. Comprobar con `sudo iptables -S DOCKER-USER` y `sudo ip6tables -S DOCKER-USER` (deben aparecer las dos reglas DROP) y con `sudo ufw status` (activo, con 22, 80 y 443 permitidos).

  Comprobar desde fuera del VPS (tu equipo): `Test-NetConnection 76.13.168.23 -Port 2200` debe fallar.

## 1. Prueba de red (una vez)

```bash
bash apps/support-portal/deploy/floci-ec2/probe.sh
```

Comprueba que la instancia queda viva tras su user data, que no publica puertos en 0.0.0.0, que conectada a `flashdrop_stack` llega a `orders-service:8083` y que tiene salida a `nodejs.org` y `registry.npmjs.org`. Termina la instancia al final (`--keep` para dejarla y revisarla).

Si algo falla, no sigas con el despliegue:

| Falla | Qué significa | Qué hacer |
| --- | --- | --- |
| El contenedor no sigue vivo | Floci no mantuvo la instancia | Revisar `docker logs <contenedor>` y el log de Floci |
| El user data no se ejecutó en 3 min | Floci lo corre después de preparar SSH (puede instalar OpenSSH antes) | No bloquea: `deploy.sh` ejecuta el bootstrap si el user data no terminó |
| Publica `22/tcp -> 0.0.0.0:22xx` | Floci siempre publica el SSH de la instancia | Aplicar la regla `DOCKER-USER` de §0 (luego la advertencia se puede ignorar) |
| Publica otro puerto en 0.0.0.0 | La instancia tiene una regla de ingreso CIDR | Quitar la regla del security group; no debe haber ninguna |
| No llega a orders-service | La red `flashdrop_stack` no se puede conectar o tiene otro nombre | `docker network ls`; ajustar `STACK_NETWORK=...` |
| Sin salida a internet | La instancia no puede instalar Node | Habilitar salida de la red de la VPC o preparar una imagen con Node |

## 2. Desplegar o actualizar

```bash
bash apps/support-portal/deploy/floci-ec2/deploy.sh
```

- Primera vez: crea la instancia `flashdrop-support-portal` y espera el bootstrap (unos minutos).
- Siguientes: reutiliza la instancia, respalda la base en `~/backups/support-portal/` y activa la versión nueva (quedan las 3 últimas en la instancia).
- Solo despliega commits: si `apps/support-portal` tiene cambios sin commit, se detiene.
- Variables opcionales: `STACK_ENV` (otro `.env`), `STACK_NETWORK`, `PORTAL_PORT`, `FLASHDROP_ALLOWED_HOSTS` (dominio o host extra), `FLASHDROP_COOKIE_SECURE` y `FLASHDROP_TRUSTED_PROXIES` (publicación con HTTPS, §4) y `FLASHDROP_TOTP_ROLES`.
- **2FA**: por defecto **todos los perfiles** deben activar el segundo factor (TOTP) la próxima vez que entren (`FLASHDROP_TOTP_ROLES=*`). `FLASHDROP_TOTP_ROLES=admin,supervision` lo exige solo a esos perfiles y `FLASHDROP_TOTP_ROLES=` (vacío) a ninguno; los perfiles no obligados pueden activarlo por su cuenta desde la barra superior. Si alguien pierde el celular, Administración lo reinicia en **Personal y accesos → Editar acceso**.

Al terminar muestra el comando del túnel y cómo obtener el código de la primera cuenta:

```bash
ssh -N -L 3000:<ip-de-la-instancia>:3000 dev@<vps>
# abrir http://localhost:3000 (mismo puerto local: el portal valida el Host)
```

La primera cuenta (Administración) se crea en la pantalla inicial con el código que aparece en el log; las demás cuentas se crean desde **Personal y accesos**.

## 3. Operación

```bash
C=$(docker ps --format '{{.Names}}' | grep -F "$(aws --endpoint-url http://127.0.0.1:4566 --region us-east-1 --output text ec2 describe-instances --filters Name=tag:Name,Values=flashdrop-support-portal --query 'Reservations[].Instances[].InstanceId')")
docker exec "$C" tail -n 100 /var/log/support-portal/portal.log   # log del portal
docker exec "$C" pgrep -af "server/index.ts"                       # proceso vivo
```

- **Datos**: la base SQLite vive dentro de la instancia (`/var/lib/support-portal`). Sobrevive a stop/start, **no a terminate**. Para restaurar un respaldo: copiarlo con `docker cp` a esa ruta como `flashdrop.sqlite`, con dueño `portal`, y reiniciar el proceso (`pkill -u portal -f server/index.ts`; el supervisor lo relanza).
- **Después de un stop/start** de la instancia, volver a correr `deploy.sh`: relanza el supervisor y reconecta la red si hiciera falta.
- **Rollback**: `git checkout <commit anterior>` en el VPS y `deploy.sh` (exige árbol limpio en `apps/support-portal`), o restaurar el respaldo de la base si el problema son los datos.
- **Rotar la clave interna**: actualizar `gateway/docker/.env`, recrear los servicios del stack y volver a correr `deploy.sh`.

## 4. Publicar con HTTPS (nginx + Let's Encrypt)

El navegador se conecta por HTTPS a nginx en el VPS; nginx termina el TLS y reenvía al portal por la red interna (`<ip-de-la-instancia>:3000`). La clave interna y la base no salen del servidor. Ejemplo con `soporte.gessof.cl`:

1. **DNS**: registro A `soporte` → IP pública del VPS. Comprobar con `dig +short soporte.gessof.cl`.
2. **Puertos de Floci cerrados**: aplicar la regla `DOCKER-USER` de §0.
3. **Desplegar con el dominio** (el proxy de confianza se detecta solo):

   ```bash
   FLASHDROP_ALLOWED_HOSTS=soporte.gessof.cl FLASHDROP_COOKIE_SECURE=true \
     bash apps/support-portal/deploy/floci-ec2/deploy.sh
   ```

4. **Sitio de nginx** en `/etc/nginx/sites-available/soporte` (reemplazar `<ip-de-la-instancia>`, la que muestra `deploy.sh`):

   ```nginx
   server {
     listen 80;
     server_name soporte.gessof.cl;
     client_max_body_size 64k;
     location / {
       proxy_pass http://<ip-de-la-instancia>:3000;
       proxy_set_header Host $host;
       proxy_set_header X-Forwarded-For $remote_addr;   # reemplaza, no agrega: el portal usa la última IP
       proxy_set_header X-Forwarded-Proto $scheme;
       proxy_read_timeout 30s;
     }
   }
   ```

   ```bash
   sudo ln -s /etc/nginx/sites-available/soporte /etc/nginx/sites-enabled/soporte
   sudo nginx -t && sudo systemctl reload nginx
   ```

5. **Certificado** (gratis, se renueva solo cada 90 días):

   ```bash
   sudo apt-get install -y certbot python3-certbot-nginx
   sudo ufw allow 80/tcp && sudo ufw allow 443/tcp
   sudo certbot --nginx -d soporte.gessof.cl --redirect
   sudo certbot renew --dry-run
   ```

6. **Comprobar desde fuera**: `http://` redirige a `https://`; el certificado es válido; la respuesta trae `Strict-Transport-Security` y la cookie `Secure; HttpOnly; SameSite=Strict`; Administración debe activar el 2FA antes de operar; `Test-NetConnection <ip-del-vps> -Port 2200` falla.

El túnel SSH de §2 sigue funcionando como acceso de emergencia. **Vuelta atrás**: quitar el enlace de `sites-enabled`, recargar nginx y cerrar el 443; los datos no se tocan.
