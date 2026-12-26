# FlashDrop Backend

Backend de FlashDrop, aplicación de delivery. Refactorizado de monolito Node.js a una arquitectura de 5 microservicios Spring Boot (hexagonal) con API Gateway Fastify/TypeScript y dos aplicaciones web en `apps/`, desplegado sobre [FloCI](infra/floci/INFRASTRUCTURE.md) (emulador local de AWS).

## Arquitectura

```text
      App Mobile (Flutter)    Web (apps/web)    Portal Soporte (apps/support-portal)
               │                    │                          │
               └──────────┬─────────┘                          │ (/api/internal/support/*)
                          ▼                                    │
              ┌──────────────────────┐                         │
              │     API Gateway      │  Fastify + TypeScript   │
              │       :3000          │  Reverse proxy + mw     │
              └──────────┬───────────┘                         │
                         │                                     │
   ┌──────────┬──────────┼──────────┬──────────┐               │
   ▼          ▼          ▼          ▼          ▼               ▼
┌────────┐ ┌────────┐ ┌────────┐ ┌────────┐ ┌────────┐   (X-Internal-Api-Key)
│  Auth  │ │Catalog │ │ Orders │ │Delivery│ │Reviews │
│  :8081 │ │  :8082 │ │  :8083 │ │  :8084 │ │  :8085 │
└───┬────┘ └───┬────┘ └───┬────┘ └───┬────┘ └───┬────┘
    ▼          ▼          ▼          ▼          ▼
 auth_db   catalog_db  orders_db delivery_db reviews_db
    (PostgreSQL 16 — bases separadas vía RDS FloCI)
```

Cada servicio expone su API pública por el gateway (`/api/<servicio>/*`) y consume datos ajenos únicamente vía endpoints internos del servicio dueño (`/api/internal/*`, protegidos con `X-Internal-Api-Key`).

## Stack

| Componente | Tecnología |
|---|---|
| API Gateway | Fastify 5, TypeScript, Node.js 20, pnpm 9 |
| Microservicios | 5 servicios Spring Boot 3, Java 21, arquitectura hexagonal |
| Web (`apps/web`) | React 19, Vite 8, TypeScript 6, Tailwind CSS v4, React Router 7, pnpm |
| Portal de Soporte (`apps/support-portal`) | React 19, Vite 8, Express, SQLite local, Node.js 24+, pnpm |
| Persistencia | PostgreSQL 16 (5 bases independientes) |
| Cache / Rate-limit | Redis 7 |
| Build (auth, catalog, delivery, reviews, shared-observability) | Gradle (Kotlin DSL) |
| Build (orders) | Maven |
| Containerización | Docker multi-stage (Eclipse Temurin 21) |
| Orquestación / Infra local | FloCI (emulador AWS: RDS, ECS, Secrets Manager) + Docker Compose |

## Estructura del repo

```text
.
├── services/                       # Microservicios
│   ├── auth-service/               # Spring Boot + Gradle, puerto 8081
│   ├── catalog-service/            # Spring Boot + Gradle, puerto 8082
│   ├── orders-service/             # Spring Boot + Maven, puerto 8083
│   ├── delivery-service/           # Spring Boot + Gradle, puerto 8084
│   ├── reviews-service/            # Spring Boot + Gradle, puerto 8085
│   └── shared-observability/       # Módulo Gradle compartido (logging, tracing, error catalog)
│
├── gateway/                        # API Gateway Fastify/TypeScript
│   ├── src/                        # Código fuente
│   ├── docker/                     # Dockerfile y compose (incluye Prometheus, Grafana, Dozzle)
│   ├── specs/                      # Especificaciones técnicas
│   └── docs/                       # Documentación auto-generada
│
├── apps/                           # Aplicaciones frontend (proyectos pnpm autónomos)
│   ├── web/                        # App web (Cliente, Mi Tienda y Repartidor)
│   └── support-portal/             # Panel de administración y soporte (OPS V1)
│
├── infra/
│   ├── floci/                      # Definiciones de infra local (RDS, ECS, Secrets Manager)
│   │   ├── INFRASTRUCTURE.md       # Fuente de verdad del entorno (puertos, usuarios, secrets)
│   │   └── task-definitions/       # ECS task definitions por servicio (incluye reviews y gateway)
│   ├── demo-images/                # Recursos para demos
│   └── handoffs/                   # Handoffs operativos
│
├── openspec/                       # Especificaciones de contratos inter-servicio
├── qa/e2e/                         # Pruebas end-to-end
├── tests/load/                     # Pruebas de carga
├── docs/                           # Runbooks y planes (p. ej. docs/deploy.md)
│
├── references/                     # Material histórico (no usar para desarrollo activo)
│   ├── monolith/                   # El monolito original Node.js + Vercel
│   ├── juniors-history/            # Docs del proceso de los juniors
│   ├── migration-plan/             # Plan de migración monolito → microservicios
│   └── archived-coolify/           # Artefactos de un setup Coolify previo (archivado, histórico)
│
├── .github/workflows/              # CI y CD por servicio/app + deploy reutilizable
├── .gitignore
└── README.md
```

## Servicios

### Auth Service (puerto 8081)

Identidad, autenticación y autorización. Dueño de las tablas `users`, `login`, `roles`, `user_has_roles`, `refresh_tokens`.

Endpoints internos expuestos:
- `GET /api/internal/users/{userId}` → `{ id, name, lastName, email, phone }`
- `GET /api/internal/users/{userId}/roles` → `[{ id, name }]`
- `/api/internal/support/users/*` → gestión/suspensión de usuarios desde el portal de soporte

### Catalog Service (puerto 8082)

Productos, categorías y restaurantes. Dueño de `categories`, `products`, `restaurant`.

Endpoints internos:
- `GET /api/internal/products?ids={id1,id2,...}` → productos con precio y disponibilidad
- `GET /api/internal/restaurants/{restaurantId}` → datos del restaurante
- `GET /api/internal/restaurants?userId={userId}` → restaurante por dueño
- `/api/internal/support/restaurants/*` → búsqueda, ficha y pausas auditadas desde soporte

### Orders Service (puerto 8083)

Pedidos y reportes de soporte. Dueño de `orders`, `order_items`, `client`.

Endpoints públicos destacados:
- `/api/orders/*` → creación, listado, cambio de estado y reclamo
- `/api/support/tickets/*` → reportes/tickets creados por los usuarios

Endpoints internos:
- `GET /api/internal/orders?ids={id1,id2,...}` → órdenes con dirección y `restaurant_id`
- `GET /api/internal/orders/{id}` → resumen de orden (consumido por `reviews-service`)
- `/api/internal/support/*` → búsqueda de pedidos, detalle con historial de estados/pago, métricas de restaurante y liberación de pedidos de repartidores bloqueados

### Delivery Service (puerto 8084)

Repartidores y rutas. Dueño de `delivery_db` (PostgreSQL, schema `internal`), accedido vía Spring Data JPA + Flyway. Reemplaza el adaptador anterior que leía las tablas `delivery` y `delivery_routes` vía Supabase REST.

Endpoints internos:
- `GET /api/internal/delivery-persons?userId={userId}` → perfil del repartidor
- `POST /api/internal/routes` → crea ruta de entrega para una orden
- `PATCH /api/internal/routes/{orderId}/status` → actualiza estado de ruta
- `/api/internal/support/delivery-persons/*` → búsqueda, ficha y bloqueo/desbloqueo auditado de repartidores (sincronizado con `/claim` en `orders-service`)

Inter-service: `delivery-service` lee datos de `orders-service` vía HTTP (`HttpOrderServiceClientAdapter`). El cliente REST envía `X-Internal-Api-Key` en cada request y tiene graceful degradation: si `orders-service` no responde, retorna lista vacía (loggea WARN con trace ID). Perfil `mock-orders` activa un mock para desarrollo local sin necesidad de correr `orders-service`.

### Reviews Service (puerto 8085)

Reseñas y calificaciones. Dueño de `reviews_db` (PostgreSQL, schema `internal`, tabla `internal.reviews`), con migraciones Flyway. Contrato OpenAPI en [`services/reviews-service/openapi.yaml`](services/reviews-service/openapi.yaml).

Endpoints públicos:
- `POST /api/reviews` → crear reseña
- `GET /api/reviews/pending/{orderId}` → reseñas pendientes de una orden
- `GET /api/reviews/{targetType}/{targetId}` → reseñas por objetivo
- `GET /api/users/me/reviews` → reseñas del usuario autenticado

Endpoints internos:
- `GET /api/internal/reviews/aggregates?targetType=...&ids=...` → agregados de calificación

Inter-service: consume `orders-service` (`GET /api/internal/orders/{id}`) y `catalog-service` (`GET /api/internal/restaurants?userId=...` y membresía) vía HTTP con `X-Internal-Api-Key`.

### Shared Observability (módulo Gradle)

Librería compartida por los servicios Gradle. Provee:
- `CorrelationIdFilter`: propaga `X-Request-Id` entre servicios
- `ApiError` y `ErrorCatalog`: formato de error consistente (`{ status, error, message }`)
- `TraceContext`: logging estructurado con contexto de tracing
- `InternalApiKeyFilter`: valida el header `X-Internal-Api-Key` en `/api/internal/*`
- Configuración auto-instalable vía Spring Boot `AutoConfiguration.imports`

## Aplicaciones frontend (`apps/`)

- **[`apps/web`](apps/web/README.md)** (`flashdrop-web`): app web para los roles **Cliente**, **Mi Tienda** y **Repartidor** (React 19, Vite 8, TypeScript 6, Tailwind CSS v4, React Router 7, Vitest). Proyecto pnpm autónomo.
- **[`apps/support-portal`](apps/support-portal/README.md)** (`flashdrop-admin`): panel de administración y soporte (OPS V1). Incluye búsqueda/ficha/acciones de **repartidores** (bloqueo y liberación de pedidos), **restaurantes** (pausas y métricas), **pedidos**, **reportes de la app**, **personal y accesos** y **auditoría** con filtros, paginación y exportación. Requiere Node.js 24+.

## API pública (vía Gateway)

| Path público | Servicio | Notas |
|---|---|---|
| `/api/auth/*` | Auth | Login, registro, refresh token, perfil |
| `/api/catalog/*` | Catalog | Listar productos, categorías, restaurantes |
| `/api/orders/*` | Orders | Crear orden, listar, cambiar estado, reclamar |
| `/api/delivery/*` | Delivery | Rutas, repartidores disponibles |
| `/api/reviews/*` | Reviews | Crear y consultar reseñas |
| `/api/support/tickets/*` | Orders | Tickets/reportes de soporte creados por usuarios |
| `/api/internal/*` | varios | Solo entre servicios y soporte (header `X-Internal-Api-Key`) |

## Desarrollo local

### Pre-requisitos

- JDK 21 (Temurin recomendado)
- Node.js 20.19+ y pnpm 9 (gateway y `apps/web`)
- Node.js 24+ y pnpm (para `apps/support-portal`)
- Docker (para Postgres y Redis en local)
- Gradle wrapper o Maven wrapper (cada proyecto los incluye)

### Levantar dependencias

```bash
# Levantar Postgres y Redis
docker run -d --name flashdrop-postgres -p 5432:5432 \
  -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD=devpass \
  postgres:16-alpine

docker run -d --name flashdrop-redis -p 6379:6379 redis:7-alpine

# Crear las 4 bases originales y usuarios <servicio>_svc (script archivado
# del setup Coolify previo — sigue sirviendo para dev local porque matchea
# los defaults de application*.yml; para reviews_db crearla aparte si hace falta).
psql -h localhost -U postgres -f references/archived-coolify/01-postgres-init.sql
```

> **Nota**: para FloCI el script anterior **no aplica** — los usuarios reales
> son `<servicio>_app` y las bases viven vía `aws --endpoint-url
> http://127.0.0.1:4566 rds ...`. Ver `infra/floci/INFRASTRUCTURE.md` §4.

### Correr un servicio o app

```bash
# Auth
cd services/auth-service
./gradlew bootRun

# Catalog
cd services/catalog-service
./gradlew bootRun

# Orders (Maven)
cd services/orders-service
./mvnw spring-boot:run

# Delivery
cd services/delivery-service
./gradlew bootRun

# Reviews
cd services/reviews-service
./gradlew bootRun

# Gateway
cd gateway
pnpm install
pnpm dev

# Web (Cliente, Mi Tienda, Repartidor)
cd apps/web
pnpm install
pnpm dev

# Portal de Soporte (Node 24+)
cd apps/support-portal
pnpm install
pnpm dev
```

### Variables de entorno mínimas (ejemplo para Auth)

```bash
SPRING_PROFILES_ACTIVE=local
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/auth_db
SPRING_DATASOURCE_USERNAME=auth_svc
SPRING_DATASOURCE_PASSWORD=devpass
INTERNAL_API_KEY=dev-key
AUTH_SERVICE_URL=http://localhost:8081
```

La plantilla completa de variables compartidas del setup Coolify previo está en
[`references/archived-coolify/env.shared.template`](references/archived-coolify/env.shared.template)
(solo referencia histórica).

## Deploy en FloCI

Referencia operativa completa: **[`infra/floci/INFRASTRUCTURE.md`](infra/floci/INFRASTRUCTURE.md)**.

El deploy automatizado por CD (el que corre hoy con GitHub Actions) está
documentado en **[`docs/deploy.md`](docs/deploy.md)**.

FloCI es un emulador local de AWS (RDS, ECS, Secrets Manager) que corre
sobre un VPS y se opera vía AWS CLI con `--endpoint-url http://127.0.0.1:4566`.
Las bases Postgres y los servicios se levantan dentro del contenedor FloCI,
y los servicios se comunican entre sí por la red bridge `floci_default`.

Resumen del flujo:

1. **Verificar estado actual** de bases (`aws rds describe-db-instances`) y
   secrets (`aws secretsmanager list-secrets`). Las bases (`auth_db`,
   `catalog_db`, `orders_db`, `delivery_db`, `reviews_db`) están mapeadas en
   `INFRASTRUCTURE.md` §4.
2. **Asegurar que existe `flashdrop/internal-api-key`** en Secrets Manager
   (un solo secret compartido entre los servicios y el portal de soporte). Si
   cada deployment usa su propio valor, las llamadas `/api/internal/*` empiezan
   a devolver 403.
3. **Build de imágenes** localmente en el VPS (`/home/dev/dbuild/`) o en CI.
4. **Levantar los servicios** con `docker compose` (`gateway/docker/docker-compose.stack.yml`)
   o las ECS task definitions en `infra/floci/task-definitions/` (ver [`docs/deploy.md`](docs/deploy.md)).
5. **Smoke test**: `curl http://flashdrop-orders:8083/health` desde un
   container en `floci_default`, o vía el túnel del VPS.

## CI / CD

Los workflows de GitHub Actions viven en `.github/workflows/` (en la raíz del
repo) y están separados por servicio/app: uno de CI (build y tests) y uno de CD
(despliegue), ambos con filtros de `paths` para no disparar de más.

El CD de los servicios backend pasa por un único workflow reutilizable,
`.github/workflows/deploy.yml`, que:

- **despliega el SHA exacto que probó la CI**, no `origin/main`;
- registra el deploy en el environment `dev` de GitHub, donde la puerta de
  aprobación se puede prender cuando quieras (hoy está apagada: los deploys
  son automáticos);
- **aplica y verifica las migraciones** en cada deploy;
- **vuelve a la versión anterior** si el health check o la verificación del
  esquema fallan.

Workflows principales:

- `.github/workflows/deploy.yml` — deploy reutilizable para los servicios.
- `.github/workflows/<servicio>-cd.yml` — CD de `auth`, `catalog`, `delivery`, `orders`, `reviews` y `gateway`.
- `.github/workflows/web-cd.yml` — publica `apps/web` en S3.
- `.github/workflows/support-portal-cd.yml` — CD de `apps/support-portal`.
- `.github/workflows/<servicio|app>-ci.yml` — CI (build y tests) de cada servicio y app (`auth`, `catalog`, `delivery`, `orders`, `reviews`, `gateway`, `web`, `support-portal`).
- `.github/workflows/deploy-scripts-ci.yml` — tests de los scripts de deploy.

Runbook completo (secrets, environment `dev`, política de migraciones,
rollback manual y tests): **[`docs/deploy.md`](docs/deploy.md)**.

## Observabilidad

- **Health check agregado**: `GET /health` en el gateway consulta el health de los microservicios en paralelo. Status 200 = todo OK, 503 = alguno caído.
- **Métricas Prometheus**: `GET /metrics` en el gateway expone `gateway_http_*`, `gateway_rate_limit_*`, `gateway_circuit_breaker_*`, `gateway_jwt_*`, `gateway_cors_*`. El stack de compose (`gateway/docker/docker-compose.stack.yml`) incluye Prometheus, Grafana y Dozzle.
- **Logs estructurados**: JSON vía Pino (gateway) y Logback (servicios Spring Boot).
- **Tracing**: `X-Request-Id` se propaga entre servicios (y desde `support-portal` hacia `orders-service`) vía `shared-observability`.

## Seguridad

- **API key compartida** para endpoints internos (`/api/internal/*`, incluidos los de soporte) vía header `X-Internal-Api-Key`. Valor único guardado en `flashdrop/internal-api-key` de FloCI Secrets Manager.
- **JWT** para endpoints públicos, emitido por Auth Service, validado por el gateway vía JWKS.
- **Least-privilege en BD**: cada servicio tiene su propio usuario Postgres. En dev local es `<servicio>_svc`; en FloCI es `<servicio>_app` (provisionado por RDS) — cada usuario tiene permisos solo sobre su base.
- **Red interna de FloCI**: el gateway y los servicios se llaman entre sí por DNS del bridge `floci_default`, no exponen puertos públicos innecesariamente.

## Migración desde el monolito

Este repo es el resultado de la refactorización del monolito original Node.js + Express + Vercel + Supabase. El monolito está preservado en `references/monolith/` solo como referencia histórica — no se usa activamente.

El plan completo de la migración (de monolito a microservicios, separación de BDs, contratos de endpoints internos, estrategia de testing) está en [`references/migration-plan/MIGRATION_PLAN.md`](references/migration-plan/MIGRATION_PLAN.md).

## Documentación adicional

- [`infra/floci/INFRASTRUCTURE.md`](infra/floci/INFRASTRUCTURE.md) — fuente de verdad del entorno FloCI (puertos, usuarios, secrets, ECS tasks)
- [`docs/deploy.md`](docs/deploy.md) — runbook de CI/CD, migraciones y rollback
- [`gateway/README.md`](gateway/README.md) — documentación técnica del gateway
- [`gateway/specs/`](gateway/specs/) — especificaciones del gateway (JWT/JWKS, CORS, circuit breakers, hot-reload, observabilidad)
- [`apps/web/README.md`](apps/web/README.md) — documentación de la app web (Cliente, Mi Tienda, Repartidor)
- [`apps/support-portal/README.md`](apps/support-portal/README.md) — documentación del portal de soporte (OPS V1)
- [`services/reviews-service/openapi.yaml`](services/reviews-service/openapi.yaml) — contrato OpenAPI de `reviews-service`
- [`references/migration-plan/MIGRATION_PLAN.md`](references/migration-plan/MIGRATION_PLAN.md) — plan original de migración
- [`references/archived-coolify/`](references/archived-coolify/) — artefactos históricos del setup Coolify previo (no se usan activamente)
- [`services/auth-service/`](services/auth-service/) — endpoints internos, tests, FEEDBACK/HANDOVER del proceso
