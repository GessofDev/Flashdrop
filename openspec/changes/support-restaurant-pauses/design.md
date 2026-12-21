# Persistencia y concurrencia

V16 agrega paused_until/pause_reason a restaurant y restaurant_pause_events
con FK, identificador unico de idempotencia, accion, ejecutivo, fecha, motivo
y duracion. Solo toca la base de catalog.

SupportRestaurantUseCase abre una transaccion. En PostgreSQL, primero bloquea
la operacion mediante un advisory lock transaccional derivado del UUID;
despues bloquea la fila del comercio. Esto serializa reintentos entre replicas
y dos acciones simultaneas sobre el mismo local. La clave UUID unica de la
bitacora respalda la deduplicacion; reutilizar una clave en otra solicitud no
autoriza esa solicitud.

El cambio de pausa y su auditoria se confirman juntos o se revierten juntos.
Las actualizaciones SQL modifican exclusivamente las dos columnas de pausa.
El mapeo JPA del dueno las trata como solo lectura: guardar ubicacion, radio,
horario o interruptor no puede sobreescribir una pausa concurrente.

El perfil postgres usa estos bloqueos y persistencia. El perfil local en
memoria permite pruebas HTTP y del dominio; no certifica durabilidad ni
concurrencia distribuida. El perfil Supabase legacy no incorpora estos
endpoints nuevos. No se reactiva ninguna integracion Supabase.
