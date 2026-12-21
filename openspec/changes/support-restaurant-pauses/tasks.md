# Verificacion

- [x] Campos separados, migracion nueva e historial de pausas/reanudaciones.
- [x] isOpenAt: pausa finita, indefinida, vencimiento y horario nocturno.
- [x] Busqueda paginada, ficha y acciones internas sin datos del dueno.
- [x] Motivos obligatorios, actor e idempotencia para ambas acciones.
- [x] Conflictos con estado actual y reintentos sin duplicados.
- [x] Respuesta privada del dueno; catalogo publico e integracion orders conservados.
- [x] Pruebas HTTP con clave invalida/ausente, JWT solo y proteccion del dueno.
- [x] Gateway: comprobacion del YAML real, sin publicar rutas internas.
- [x] OpenAPI actualizado y referencias locales verificadas.
- [ ] Ejecutar SupportRestaurantPersistenceIT con PostgreSQL/Testcontainers.
- [ ] Repetir QA de extremo a extremo con portal, backend desplegado y telefono.
- [ ] Revision, PR y despliegue coordinados con el equipo.

Las pruebas PostgreSQL se omiten automaticamente si Docker no esta disponible;
no deben contarse como aprobadas. Incluyen migracion, persistencia, conservacion
del interruptor e historial, y rollback del cambio si falla su auditoria.
