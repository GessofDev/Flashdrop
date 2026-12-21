# Spec: `support-delivery-orders-contract`

## 1. Overview

Este documento formaliza los acuerdos de contrato entre `delivery-service`, `orders-service`, `auth-service` y `apps/support-portal` para el bloqueo/desbloqueo de repartidores en el Portal de Soporte 1.0 (PR #150, #153, #154 y #155 ya mergeados en `main`, más los ajustes pendientes acordados entre Sebastián y Felipe).

---

## 2. Decisiones acordadas

| # | Tema | Decisión | Servicio responsable |
| --- | --- | --- | --- |
| D1 | Bloqueo con `force=true` | `delivery-service` primero marca `active=false` (en su transacción local, guardando el evento y suspendiendo en `auth-service`) y **después** llama a `POST /api/internal/support/orders/{id}/release` en `orders-service` **sin mantener bloqueada la fila de la ruta** (`delivery_routes`). Así se cierra la ventana donde el repartidor podía volver a tomar ese mismo pedido; si el `release` falla, el repartidor igual queda bloqueado, soporte ve el `orderId` en curso y un `POST .../block` repetido con `force=true` (misma clave o clave nueva) reintenta solo el `release` mientras la ruta siga en `ASSIGNED` o `RETIRAR_PEDIDO` (sin duplicar el evento `BLOCK` ni volver a llamar a `suspend`). | `orders-service` + `delivery-service` |
| D2 | Repartidor que ya retiró el pedido (`EN_CAMINO`) | Con `force=false` responde `409` con `orderId`. Con `force=true` y ruta en `EN_CAMINO`, `delivery-service` **bloquea igual sin liberar el pedido** y devuelve el `orderId` en curso en la ficha para gestión manual de soporte. | `delivery-service` |
| D3 | Formato de respuesta en `delivery-service` | Se mantiene el envelope `ApiResponse` (`{success, message, data}`) consistente con el resto del servicio; el portal lee `data`. | `delivery-service` + `apps/support-portal` |
| D4 | Bloqueado intentando tomar pedidos (`/claim`) | `delivery-service` valida `deliveryPerson.getActive()` al inicio de `ClaimDeliveryOrdersUseCaseImpl.execute` y responde `403` con `"error": "COURIER_BLOCKED"` y `"code": "COURIER_BLOCKED"` si `active == false` (excepción dedicada, porque `AccessDeniedException` hoy mapea a `401` y `buildErrorResponse` no incluye `code`). `orders-service` valida `active` y responde el mismo `error: "COURIER_BLOCKED"` en los flujos donde consulta a `delivery-service`. | `delivery-service` + `orders-service` |
| D5 | Campo `comuna` en lista/ficha de repartidores | Queda **fuera de la 1.0**: `internal.delivery_persons` solo almacena `id, user_id, active, created_at` (la comuna hoy existe únicamente en `delivery_routes`). | Producto / 1.1 |
| D6 | Campo `motivo` en `recentFailedDeliveries` | En `delivery-service` se mantiene el estado terminal de la ruta (`Cancelado` o `Rechazado`). El motivo detallado vive en `orders-service` (`cancelReason` en el buscador); el portal lo completa desde allí. | `orders-service` + `apps/support-portal` |

---

## 3. Contratos vigentes de `delivery-service`

Base: `/api/internal/support/delivery-persons` (autenticado con `X-Internal-Api-Key`; **nunca** expuesto en el gateway público).

### 3.1 `GET /api/internal/support/delivery-persons?q=&page=&size=`
- `page >= 0`, `size` entre `1` y `50`.
- `q` numérico filtra por `id` exacto.
- `q` de texto (`2` a `60` caracteres) consulta a `auth-service` (`GET /api/internal/users/search?q=&role=Repartidor&limit=50`). Fuera de rango devuelve `400`.
- Respuesta `{success, message, data}` donde cada item expone: `id`, `userId`, `nombre` (nombre + inicial del apellido), `estado` (`ACTIVO` | `BLOQUEADO`), `entregas30d`, `cancelaciones7d`, `orderId`.

### 3.2 `GET /api/internal/support/delivery-persons/{id}`
- Mismos campos de la lista, más:
  - `activeBlock`: `{reason, blockedAt, actor}` o `null`.
  - `recentFailedDeliveries`: últimas 10 rutas `Cancelado`/`Rechazado` (`orderId`, `fecha`, `motivo`), ordenadas por `COALESCE(updatedAt, createdAt) DESC, id DESC`.

### 3.3 `POST /api/internal/support/delivery-persons/{id}/block`
- Headers obligatorios: `X-Internal-Api-Key`, `X-Support-Actor` (email válido, máx 254 chars, normalizado a minúsculas), `Idempotency-Key` (máx 128 chars).
- Body: `{ "reason": "10..500 chars sin < > ni caracteres de control", "force": false }`.
- Errores:
  - `400`: headers/body inválidos (incluye `400` propagado desde `auth-service`, nunca enmascarado como `503`).
  - `404`: repartidor inexistente.
  - `409` (`SupportConflictError`): ya bloqueado con otra `Idempotency-Key` (`currentState`), o ruta activa con `force=false` (`orderId`).
  - `503`: `auth-service` no disponible.
- Persiste el evento en `internal.delivery_person_block_events` con `UNIQUE (delivery_person_id, action, idempotency_key)`.

### 3.4 `POST /api/internal/support/delivery-persons/{id}/unblock`
- Mismos headers y validación de `reason` (sin `force`).
- Pone `active=true`, guarda el evento y llama a `POST /api/internal/support/users/{userId}/reactivate` en `auth-service`.

### 3.5 `GET /api/internal/delivery-persons`
- `DeliveryPersonResponse` expone `active` (`Boolean`) para que `orders-service` rechace repartidores bloqueados en los flujos donde lo consulta.

---

## 4. Cambios pendientes coordinados

### 4.1 `orders-service` (Felipe)
- Exponer `POST /api/internal/support/orders/{id}/release` para liberar un pedido en `orders-service` y `delivery-service` de forma coordinada.
- Validar `active` al asignar/consultar repartidores desde `orders-service`.
- Exponer `cancelReason` en el buscador de pedidos para que el portal complete el motivo detallado de entregas fallidas.

### 4.2 `delivery-service` (Sebastián — después de `orders` release)
- **Guardia en `/claim`:** verificar `deliveryPerson.getActive()` al inicio de `ClaimDeliveryOrdersUseCaseImpl.execute`; si `active == false`, lanzar una excepción dedicada mapeada en `GlobalExceptionHandler` a **`403`** con **`"error": "COURIER_BLOCKED"`** y **`"code": "COURIER_BLOCKED"`** en el JSON para alinear con `orders-service` y la app Flutter.
- **Integración con `orders` release:** en `ManageSupportDeliveryPersonBlockUseCase.block` con `force=true`, si la ruta activa está en `ASSIGNED` o `RETIRAR_PEDIDO`, primero ejecutar la transacción local (`active=false`, evento y `suspend` en `auth`) y **después**, fuera de cualquier lock de `delivery_routes`, invocar `POST /api/internal/support/orders/{id}/release` enviando `{ "courierId": <deliveryPersonId>, "reason": <motivo> }`. Si `release` falla, el repartidor permanece bloqueado y la ficha conserva el `orderId` en curso para reintentar o gestionar manualmente.
- **Reintento de `release`:** si el repartidor ya está `BLOQUEADO` y llega un `POST .../block` con `force=true` mientras siga teniendo una ruta liberable (`ASSIGNED` o `RETIRAR_PEDIDO`), `delivery-service` reintenta solo `POST /api/internal/support/orders/{id}/release` (con la misma clave o una nueva), sin duplicar el evento `BLOCK` ni volver a llamar a `suspend`, y responde `200` con la ficha actualizada. Si ya no hay ruta liberable (o la ruta está `EN_CAMINO`), una clave distinta sigue respondiendo `409`. `orders-service` no revisa `active` en su endpoint de `release`.
- **Caso `EN_CAMINO` con `force=true`:** bloquear igual sin liberar el pedido, manteniendo el `orderId` en la respuesta de la ficha para gestión manual.
