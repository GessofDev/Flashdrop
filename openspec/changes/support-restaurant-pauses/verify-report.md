# Resultado de la verificacion local

## Correcciones de la revision (21 de diciembre de 2026)

Con Docker activo, la suite completa de catalog paso 257 casos, 0 omitidos y
0 fallos, incluidas las 4 pruebas de SupportRestaurantPersistenceIT sobre
PostgreSQL 16 con la migracion V16. En Flutter pasaron 387 pruebas y
flutter analyze no reporto incidencias. El gateway no cambio y no se repitio.

Lo que sigue es la verificacion original, previa a estas correcciones.

Base backend main 143abc6. App base main beee137 (1.0.64).

| Comprobacion | Resultado |
| --- | --- |
| Catalog, suite completa Gradle | 249 casos: 222 aprobados, 27 omitidos, 0 errores/fallos |
| Catalog, nueva logica y HTTP de soporte | 17 unitarios y 5 HTTP aprobados |
| Catalog, nueva persistencia PostgreSQL | 3 omitidos; Docker no esta iniciado |
| Gateway, suite completa Vitest | 434 aprobados, 44 archivos |
| Gateway, ESLint del test modificado | Sin incidencias |
| OpenAPI de catalog | YAML valido y 86 referencias locales resueltas |
| Flutter, suite completa | 386 aprobados: 377 anteriores y 9 nuevos |
| Flutter analyze y formato de archivos modificados | Sin incidencias |
| APK 1.0.65 release | Compilada, firma validada y mismo certificado QA que 1.0.64 |
| git diff --check, ambos repositorios | Sin errores de espacios |

Las omisiones de catalog pertenecen a pruebas Testcontainers existentes y
las 3 nuevas. No se cuentan como aprobadas ni certifican la migracion en
PostgreSQL. Las nuevas pruebas pendientes verifican la migracion y estado
independiente, reanudacion conservando el interruptor, y rollback de la pausa
si falla insertar la auditoria.

Comandos de catalog:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21'
.\gradlew.bat test --console=plain
```

Comandos de gateway (desde gateway, dependencias ya instaladas):

```powershell
node node_modules/vitest/vitest.mjs run
node node_modules/eslint/bin/eslint.js tests/unit/config/docker-gateway-config.test.ts
```

La confirmacion de no exponer soporte interno se hizo contra el YAML real
desplegado mediante RouteRegistry. No se agregaron rutas ni configuraciones
al gateway. Las pruebas HTTP de catalog usan el perfil local y datos ficticios,
no el servidor del equipo. No crean reportes, pedidos ni cuentas reales.

No se modifico el servidor, no se aplico V16 en ninguna base real y no se
publicaron ni fusionaron estas ramas. Falta revision, CI con Docker y QA con
portal/telefono despues del despliegue coordinado por el equipo.
