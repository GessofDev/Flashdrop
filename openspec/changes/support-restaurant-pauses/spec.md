# Contrato

- GET /api/internal/support/restaurants?q=&page=0&size=20: busca por nombre
  (sin distinguir mayusculas) o ID. Devuelve items, page, size, totalElements,
  totalPages. Orden por nombre/ID, size maximo 50 y q de hasta 100 caracteres.
- Cada item: id, name, address, status (ABIERTO/CERRADO/PAUSADO), pausedUntil
  y pauseReason. No se incluyen datos personales del dueno.
- GET /{id}: suma hours y pauseHistory, con action, actor, occurredAt, reason,
  duration, pausedUntil e identificadores de la operacion.
- POST /{id}/pause: body reason y duration ONE_HOUR/UNTIL_CLOSE/INDEFINITE.
- POST /{id}/resume: body reason. El motivo de reanudacion es propio, no una
  copia del motivo que origino la pausa.
- Ambas escrituras exigen X-Internal-Api-Key, X-Support-Actor (correo del
  ejecutivo) e Idempotency-Key de 1 a 128 caracteres. Motivo obligatorio de 10 a 500 caracteres,
  sin HTML ni controles. Devuelven la ficha actualizada.
- Un reintento de una operacion exitosa con la misma clave y contenido no
  vuelve a ejecutarla: responde con la ficha actual, sin extender la pausa
  ni reanudar una pausa posterior. Cambiar contenido, actor, entidad o accion
  reutilizando esa clave devuelve 409, aunque el comercio solicitado no exista
  (en ese caso currentState es null).
- Un estado incompatible devuelve 409 con status, error, message y currentState.
  Errores de validacion 400; clave interna invalida 403; ID inexistente 404.

## Tiempo y estado

Fechas ISO-8601 con zona en las respuestas. Se calculan y guardan en la hora
local del catalog (catalog.store-timezone, America/Santiago por defecto),
igual que su horario existente. INDEFINITE tiene pausedUntil null
y pauseReason no nulo; sin pausa ambos son null. Una pausa finita vence al
alcanzar su limite, sin scheduler ni escrituras de limpieza. El historial se
conserva; la respuesta del dueno oculta metadatos de una pausa ya vencida.

UNTIL_CLOSE usa el primer cierre futuro de los tramos de hoy, incluyendo un
turno nocturno iniciado ayer. Si no hay un cierre calculable, responde 400
y pide usar ONE_HOUR o INDEFINITE: no inventa medianoche ni un horario.

PAUSADO tiene prioridad sobre el horario y acceptingOrders. Al vencer o
reanudar se vuelve a calcular isOpenAt(): no fuerza a abrir un local que el
dueno habia cerrado o que esta fuera de horario.

## Privacidad y compatibilidad

Solo la respuesta del dueno agrega pausedUntil/pauseReason; el catalogo
publico sigue devolviendo open=false sin exponer motivo ni ejecutivo.
La API interna usada por orders conserva sus campos y usa isOpenAt().
No hay rutas /api/internal/support en el gateway desplegado. No se agrega
ninguna ni se envia una clave interna desde Flutter.
