# FlashDrop OPS V1 local

Panel de Administración y Soporte basado en el prototipo visual y las políticas confirmadas en [docs/FlashDrop_V1_Flujo_Integral.md](docs/FlashDrop_V1_Flujo_Integral.md).

## Ejecutar

Requiere Node.js 24 o superior y pnpm (como el resto del monorepo).

> Estado: portal importado desde el prototipo original (repo `kk122139/Portal-administrador-flashdrop`). Sus casos locales siguen en su propia base SQLite; los reportes que los usuarios crean en la app se ven en **Reportes de la app** (ver más abajo).

    cd apps/support-portal
    pnpm install
    pnpm dev

Abrir http://127.0.0.1:3000. La primera pantalla permite crear Administración con correo, contraseña de al menos 12 caracteres y el código de instalación mostrado en la terminal. El código cambia al reiniciar mientras no exista una cuenta; no se devuelve por la API. Desde **Personal y accesos** se crean Atención, Operaciones, Supervisión, Finanzas y Análisis. Cambiar permisos, desactivar o restablecer contraseña revoca las sesiones de esa cuenta.

La base local se crea en data/flashdrop.sqlite y se conserva al reiniciar. Una instalación nueva comienza sin pedidos ficticios. Para una demostración, configura FLASHDROP_DEMO=true en .env antes del primer inicio de una base separada. En ese modo se importan ejemplos una sola vez, se habilita **Nuevo pedido de prueba** y la terminal muestra un PIN temporal que cambia en cada arranque. El PIN de demostración solo valida pedidos marcados como ejemplos y no sustituye la integración de códigos reales. Desactivar el modo no borra datos existentes. Fuera del modo demostración el menú muestra solo los módulos conectados a datos reales: **Reportes de la app**, **Personal y accesos** y **Auditoría**.

Al abrir un reporte de la app, el portal trae su versión vigente desde orders-service y muestra el pedido asociado: datos, productos, totales, la línea de tiempo «Qué pasó» (aceptación, operaciones del repartidor, cancelación o rechazo con su motivo y reembolsos) y un diagnóstico corto. También muestra el medio de pago y la hora de entrega; si orders envía `statusHistory`, la línea de tiempo muestra cada cambio de estado con el rol de quien lo hizo (los pedidos anteriores a ese cambio siguen usando las fechas sueltas). Cada solicitud lleva un código de referencia (cabecera `X-Request-Id`, también enviado a orders-service). Cuando algo falla del lado del servidor, el ejecutivo ve ese código con el botón **Copiar para desarrollo**, y el log del portal guarda la causa con `[ref CÓDIGO]`.

Para probar el resultado compilado:

    pnpm build
    pnpm start

Cerrar el proceso de desarrollo antes de iniciar el compilado en el mismo puerto.

## Tecnologías

- React y TypeScript para la interfaz y los tipos compartidos.
- Vite y Tailwind CSS para conservar el diseño y desarrollar con recarga de interfaz.
- Node.js y Express para la API local y los permisos por sesión.
- SQLite para persistencia transaccional en un archivo durante esta etapa local.
- Pruebas de integración mediante node:test.

La API y la interfaz comparten el origen. La sesión usa una cookie HttpOnly y SameSite estricto, token CSRF, vencimiento y comprobación de usuario activo. Las contraseñas se guardan con scrypt y sal aleatoria. El servidor escucha únicamente en 127.0.0.1.

## Espacios y responsabilidades

| Perfil | Operación disponible |
| --- | --- |
| Atención | Incidentes, contactos, antecedentes, apelaciones, devoluciones claras y solicitudes de cortesía |
| Operaciones | Asignar antes del retiro, etapas, dirección, extensión, contactos, cancelaciones y preparar excepciones de PIN o pagos |
| Supervisión | Decidir PIN, pagos excepcionales y reembolsos disputados. Revisar apelaciones con persona distinta |
| Administración | Personal, documentos y altas, suspensión/reactivación, campañas, cortesías, disputas de comercio, acuerdos de deuda y auditoría |
| Finanzas | Registrar comprobantes de pagos aprobados, ajustes, notificaciones, disputas y cierres mensuales |
| Análisis | Agregados calculados por servidor |

## Funcionalidad conectada

- Persistencia de pedidos, incidentes, participantes y decisiones.
- Control de versión para evitar sobrescribir cambios de otra sesión.
- Clave de idempotencia por operación para recuperar resultados sin duplicar pagos o aprobaciones.
- Estado de pedido independiente de su incidente y obligaciones financieras.
- Reembolso parcial o total con saldo por concepto y revisión de disputados.
- Pago excepcional con preparación de Operaciones, decisión de Supervisión y comprobante de Finanzas.
- Entrega presencial con PIN y autorización excepcional separada.
- Dirección con límite de 500 metros adicionales y consentimiento registrado.
- Cancelación según causa y etapa. Ausencia requiere llegada, cinco minutos, dos contactos y verificación.
- Plazos de búsqueda y atraso revisados cada cinco segundos y al consultar o modificar datos.
- Objetivos de primera atención y alertas de escalamiento.
- Ajustes al comercio con notificación válida, siete días de disputa, firmeza, cierre mensual y cuenta por cobrar.
- Documentos, altas, campañas de comida con financiador registrado y cortesías autorizadas por Administración.
- Historial de operaciones con cadena de hashes y exportación CSV.

Los importes de comida preparada, las distancias, las notificaciones válidas y los comprobantes externos son antecedentes declarados por una persona autorizada y conservados con su motivo.

## Integraciones por completar

La pasarela sigue por definir. Una devolución aprobada conserva el estado **aprobado pendiente de pasarela**. Los pagos excepcionales se registran después de ejecutarse manualmente por un canal externo.

Comunicaciones, GPS, mapas, archivos documentales y entrega de códigos necesitan sus proveedores e interfaces. Contactos y comprobantes se registran manualmente en esta instalación. Los documentos del participante son fichas de revisión. Las campañas quedan configuradas para conectarse posteriormente al checkout del cliente.

Las tarifas, cobertura, requisitos documentales y calendarios de liquidación deben cargarse con los valores de negocio. Los pedidos del modo demostración son ejemplos del prototipo y la app de cliente queda para la siguiente etapa acordada.

## Verificación

    pnpm check
    pnpm test
    pnpm build

Las pruebas usan bases temporales aisladas. Cubren permisos, CSRF, revocación, idempotencia, saldo reembolsable, excepciones PIN, estados finales, ausencia, dirección, plazos, disputas, deuda, persistencia y primera atención.

## Configuración local

Se puede copiar .env.example a .env para configurar PORT y, opcionalmente, FLASHDROP_DB. La carpeta data y las variables locales están excluidas de Git.

Para respaldar la instalación, detener el servidor y copiar data. Al reiniciarlo se reutilizan las cuentas y los registros existentes.

## Referencias de las tecnologías

- [React con TypeScript](https://react.dev/learn/typescript)
- [Guía de Vite](https://vite.dev/guide/)
- [Seguridad de aplicaciones Express](https://expressjs.com/en/advanced/best-practice-security.html)
- [SQLite en Node.js](https://nodejs.org/api/sqlite.html)


## Preparación para revisión de seguridad

El backend se ejecuta directamente en Node.js 24 usando TypeScript con tipos eliminables; no necesita tsx en tiempo de ejecución. React mantiene la interfaz. Esta instalación escucha exclusivamente en 127.0.0.1 y no es una configuración para exposición pública.

Se incorporan código de instalación fuera de banda, scrypt con parámetros registrados y compatibilidad con hashes previos, verificación asíncrona limitada, límites por IP y cuenta, máximo de sesiones, CSRF, validación estricta de Host y Origin, límites JSON, permisos antes de devolver resultados idempotentes y proyecciones de datos por perfil. La CSP usa un nonce para los scripts de desarrollo. Las referencias HTML del prototipo se conservan en references/aistudio fuera de public.

La cookie local usa HttpOnly y SameSite=Strict sobre HTTP de loopback. Para publicar se requiere diseñar HTTPS, cookies Secure, orígenes explícitos, proxy confiable, protección del despliegue, respaldo y gestión de secretos. No basta cambiar la dirección de escucha. La cadena de hashes del historial detecta modificaciones parciales; no protege frente a alguien que controle la base y pueda recalcular toda la cadena.

La revisión de esta iteración sigue el modo de orientación de https://github.com/cloudflare/security-audit-skill. No constituye una auditoría completa ni una garantía de aprobación. Se añadieron regresiones específicas; su ejecución y la compilación de esta iteración quedan pendientes porque Docker Desktop devuelve HTTP 500 al consultar su motor Linux. Los resultados anteriores al endurecimiento no validan estos cambios. La guía exige aislamiento del sistema operativo antes de ejecutar código del proyecto.

Validación realizada en esta iteración: análisis de sintaxis con el parser confiable de Babel sobre 11 archivos modificados y comprobación de TypeScript eliminable para los archivos .ts del servidor y sus datos compartidos. Todos se analizaron sin errores de sintaxis. Esto no sustituye comprobación de tipos, compilación, pruebas funcionales ni auditoría de dependencias.

## Reportes de la app (FlashDrop)

La sección **Reportes de la app** muestra los reportes que clientes, repartidores y locales crean desde la app, guardados en `orders-service`. El servidor del portal los sincroniza cada `FLASHDROP_SYNC_MS` (30 s por defecto) contra `/api/internal/support/tickets` y guarda una copia en SQLite (`app_tickets`), así la lista carga aunque FlashDrop esté lento.

Configuración (en `.env`, nunca en el código):

| Variable | Uso |
| --- | --- |
| `FLASHDROP_ORDERS_URL` | URL de orders-service visible desde el portal, por ejemplo `http://orders-service:8083`. |
| `FLASHDROP_DELIVERY_URL` | URL de delivery-service, por ejemplo `http://delivery-service:8084`. Activa la sección **Repartidores**. |
| `FLASHDROP_CATALOG_URL` | URL de catalog-service, por ejemplo `http://catalog-service:8082`. Activa la sección **Restaurantes**. |
| `FLASHDROP_INTERNAL_API_KEY` | La misma `INTERNAL_API_KEY` del stack. Solo la usa el servidor del portal; el navegador nunca la recibe. |
| `FLASHDROP_SYNC_MS` | Intervalo de sincronización (mínimo 5000). |
| `FLASHDROP_TIMEOUT_MS` | Tiempo máximo por llamada a FlashDrop (8000 por defecto). |
| `HOST` | Dirección de escucha (`127.0.0.1` por defecto; `0.0.0.0` solo en la EC2 de Floci). |
| `FLASHDROP_ALLOWED_HOSTS` | Hosts extra aceptados además de `127.0.0.1`/`localhost`, separados por coma (por ejemplo `100.64.0.5:3000`). |
| `FLASHDROP_COOKIE_SECURE` | `true` con HTTPS delante (nginx): cookie `Secure`, cabecera HSTS y se acepta el origen `https://` del host permitido. |
| `FLASHDROP_TRUSTED_PROXIES` | IP del proxy (nginx) desde la que se acepta `X-Forwarded-For` para el límite de intentos por IP. Desde cualquier otra IP la cabecera se ignora. |
| `FLASHDROP_TOTP_ROLES` | Perfiles que deben usar segundo factor (TOTP), separados por coma; `*` = todos. Vacío: opcional para todos. |

### Segundo factor (2FA)

TOTP (RFC 6238) con cualquier app de autenticación: Google Authenticator, Microsoft Authenticator o Authy. Se implementa con `node:crypto`, sin servicios externos ni SMS. Al entrar, si la contraseña es correcta y la cuenta tiene 2FA, se pide el código de 6 dígitos; cada código sirve una sola vez y se acepta ±30 s de desfase del reloj. Los intentos cuentan en el mismo límite por cuenta del login. Un perfil incluido en `FLASHDROP_TOTP_ROLES` sin 2FA solo puede activarlo (QR) o cerrar sesión. Administración puede reiniciar el 2FA de una cuenta desde **Personal y accesos** (cierra sus sesiones y queda en la auditoría). La clave TOTP se guarda en la base SQLite del portal, que solo vive dentro de la instancia.

Despliegue en el servidor: ver [deploy/floci-ec2/README.md](deploy/floci-ec2/README.md).

Sin `FLASHDROP_ORDERS_URL` y `FLASHDROP_INTERNAL_API_KEY` la sección se muestra desactivada y el resto del portal funciona igual.

Qué puede hacer el agente (perfiles Atención, Operaciones, Supervisión y Administración):

- **Tomar caso**: queda como responsable con su correo de la cuenta del portal (se envía como `X-Support-Actor`).
- **Responder**: el usuario lo ve en la app y el reporte pasa a "Esperando al usuario".
- **Cambiar prioridad**, **marcar como resuelto** (con resumen), **reabrir** o **cerrar** un resuelto.

Cada cambio envía la versión que el agente vio; si otro agente lo modificó antes, FlashDrop responde 409, la copia local se actualiza y el agente vuelve a revisar. Cada respuesta y cambio queda en la auditoría del portal (`app_ticket_reply`, `app_ticket_update`).

## Pedidos

La sección **Pedidos** busca en `orders-service` (`GET /api/internal/support/orders`) siempre en vivo, con los mismos perfiles que Repartidores. Se busca por código (`FD-41` o `41`) o por nombre del cliente (2 a 60 caracteres), y se filtra por estado y fecha de creación (días completos de Chile). **Ver sus pedidos**, en la ficha de un repartidor o de un restaurante, abre la búsqueda filtrada por ese id. Si la versión desplegada de orders todavía no trae el buscador, la sección lo avisa y el resto del portal funciona igual.

## Repartidores

La sección **Repartidores** consulta a `delivery-service` (`/api/internal/support/delivery-persons`) siempre en vivo, sin copia local. Se busca por nombre (2 a 60 caracteres) o por id. La ficha muestra entregas de 30 días, cancelaciones de 7 días, pedido en curso, bloqueo vigente, los últimos pedidos que no se entregaron y lo que soporte hizo desde el portal.

- **Ver** (Atención, Operaciones, Supervisión y Administración).
- **Bloquear y desbloquear** (solo Supervisión y Administración; el servidor responde 403 al resto). Exige un motivo de 10 a 500 caracteres. Si tiene un pedido en curso, la vista explica qué pasa con ese pedido y pide confirmar.
- Cada acción lleva un `Idempotency-Key` (UUID): reintentar la misma operación no la ejecuta ni la audita dos veces.
- Si delivery bloquea pero orders no logra liberar el pedido, el portal vuelve a leer la ficha: el bloqueo queda en la auditoría con esa nota, la ficha avisa que el pedido sigue asignado y **Reintentar liberar el pedido** repite el bloqueo con `force=true`, que en delivery solo reintenta la liberación (`liberacion_reintentada` o `liberacion_sin_confirmar`).
- Auditoría: `repartidor_bloqueado` y `repartidor_desbloqueado`. Si FlashDrop no confirma el resultado queda `bloqueo_sin_confirmar` o `desbloqueo_sin_confirmar`, con el código de referencia.

## Restaurantes

La sección **Restaurantes** consulta a `catalog-service` (`/api/internal/support/restaurants`) siempre en vivo. Se busca por nombre o por id. La ficha muestra dirección, estado (abierto, cerrado o pausado), horario de la semana e historial de pausas, que guarda catalog.

- **Pausar y reanudar**: mismos permisos, motivo y protección ante reintentos que en Repartidores. Se pausa por 1 hora, hasta el cierre o sin plazo; deja de recibir pedidos nuevos y los pedidos en curso siguen.
- **Métricas**: la ficha muestra los pedidos de los últimos 7, 30 o 90 días (30 por defecto), cuántos rechazó y canceló y por qué. Las calcula `orders-service` (`/api/internal/support/restaurants/{id}/metrics`) y no cuentan los pedidos que nunca se pagaron. Sin `FLASHDROP_ORDERS_URL` el cuadro no aparece; si falla, el resto de la ficha se muestra igual.
- **Hasta el cierre** necesita un horario con un cierre próximo; si no lo hay, se pide elegir otra duración.
- Auditoría: `restaurante_pausado`, `restaurante_reanudado`, `pausa_sin_confirmar` y `reanudacion_sin_confirmar`.

## Auditoría

La sección **Auditoría** (Supervisión y Administración) muestra todos los registros, de 50 en 50, con filtros por entidad, persona, acción y fecha. Las fechas son días completos de Chile. **Exportar CSV** descarga todos los registros del filtro aplicado, no solo la página visible.

El código de referencia de cada solicitud viaja como `X-Request-Id` (orders) y `X-Trace-Id` (auth, catalog y delivery).
