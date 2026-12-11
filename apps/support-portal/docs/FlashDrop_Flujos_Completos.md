# FlashDrop Admin · Flujos completos

Fecha de revisión: 6 de noviembre de 2026.

## Alcance y lectura

Este documento cubre la aplicación **administrativa** presente en `flashdrop-admin`: desde su apertura hasta el seguimiento de pedidos, resolución de problemas, gestión de participantes, consulta de métricas y administración de accesos. No se encontró el código de las apps de cliente, comercio ni repartidor. Sus pasos se incluyen como contexto externo propuesto, sin afirmar que estén implementados.

Se revisaron `src/App.tsx`, `src/main.tsx`, los componentes de `src/components/`, `src/types/index.ts`, `src/data/mockData.ts` y las propuestas administrativas del proyecto. Es un análisis estático del código; no una prueba integral de servicios reales.

**Leyenda:** **ACTUAL** = comportamiento encontrado en el prototipo; **PROPUESTO** = recorrido para completar el producto, pendiente de desarrollo o validación; **MIXTO** = combina ambos, con las diferencias explicadas. Las decisiones usan rombos. Las ramas de error incluyen recuperación o derivación; un caso pendiente no equivale a un caso resuelto.

**Importante:** los mensajes de éxito del prototipo no prueban ejecución externa. Hoy los cambios viven en memoria de React y se pierden al recargar. No hay autenticación real, persistencia, autorización en servidor ni integraciones de comunicaciones. Los textos de interfaz sobre SHA-256, SSO y auditoría inmutable no representan controles implementados.

## Índice de diagramas

| Caso | Recorrido | Estado |
|---|---|---|
| 01 | Apertura y navegación general | Actual |
| 02 | Inicio de sesión, recuperación y sesión expirada | Propuesto |
| 03 | Permisos y datos personales | Propuesto |
| 04 | Búsqueda, filtros y selección de pedido | Mixto |
| 05 | Pedido sin problemas: flujo feliz completo | Propuesto / contexto externo |
| 06 | Atención administrativa: flujo feliz de soporte | Propuesto |
| 07 | Contacto y registro de comunicaciones | Mixto |
| 08 | Demoras, ETA y aviso al cliente | Mixto |
| 09 | Asignación y reasignación de repartidor | Mixto |
| 10 | Incidentes: resolución, cierre y reapertura | Mixto |
| 11 | Entrega fallida, dirección y PIN | Propuesto |
| 12 | Pedido incorrecto, cobros y cancelaciones | Propuesto |
| 13 | Alta y validación de comercios y repartidores | Mixto |
| 14 | Suspensión y reactivación de participantes | Mixto |
| 15 | Métricas, dinero y exportación | Mixto |
| 16 | Personal, accesos y auditoría | Mixto |
| 17 | Errores técnicos, concurrencia y salida | Propuesto |

## 01 · Apertura y navegación general — ACTUAL

```mermaid
flowchart TD
    A([Abrir FlashDrop Admin]) --> B[Montar aplicación React]
    B --> C[Cargar pedidos, incidentes, participantes y auditoría simulados]
    C --> D[Perfil inicial: Soporte / Pantalla inicial: Triage]
    D --> E{Elegir módulo}
    E -->|Triage| F[Semáforo y lista de pedidos / Caso 04]
    E -->|Monitoreo| F
    E -->|Incidentes| G[Cola y detalle de incidentes / Caso 10]
    E -->|Participantes| H[Comercios y repartidores / Casos 13 y 14]
    E -->|Métricas| I[Indicadores agregados / Caso 15]
    E -->|Personal| J[Perfiles e historial / Caso 16]
    F --> E
    G --> E
    H --> E
    I --> E
    J --> E
    E -->|Cambiar perfil| K[Selector libre: Soporte, Análisis o Admin]
    K --> E
    E -->|Actualizar| L[Espera simulada de 600 ms y mensaje de sincronización]
    L --> E
    E -->|Recargar navegador| C
    E -->|Cerrar pestaña| M([Fin: cambios locales no persistidos])
```

Triage y Monitoreo muestran el mismo componente. Actualizar no obtiene datos nuevos ni recalcula el tiempo transcurrido. El selector de perfil es una demostración, no un inicio de sesión ni un mecanismo seguro de permisos. No existe cierre de sesión.

## 02 · Inicio de sesión y recuperación — PROPUESTO

```mermaid
flowchart TD
    A([Abrir app]) --> B{Carga de aplicación correcta?}
    B -->|No| C[Mostrar fallo de carga y opción de reintento]
    C --> A
    B -->|Sí| D{Sesión existente y válida?}
    D -->|Sí| M[Consultar usuario, permisos y estado de cuenta]
    D -->|No| E[Ingresar credenciales]
    E --> F{Servicio disponible?}
    F -->|No| G[Informar indisponibilidad / Reintento controlado]
    G --> E
    F -->|Sí| H{Credenciales válidas?}
    H -->|No| I{Límite de intentos alcanzado?}
    I -->|No| E
    I -->|Sí| J[Bloqueo temporal / Recuperación de acceso]
    E -->|Olvidó contraseña| J
    J --> K{Recuperación verificada y enlace vigente?}
    K -->|No| L[Solicitar nuevo enlace o derivar a administrador]
    L --> J
    K -->|Sí| E
    H -->|Sí| N[Solicitar segundo factor]
    N --> O{Código válido y vigente?}
    O -->|No| P[Reintentar, reenviar o recuperar segundo factor con verificación]
    P --> N
    O -->|Sí| M
    M --> Q{Cuenta activa con permisos?}
    Q -->|No| R([Denegar acceso y registrar intento])
    Q -->|Sí| S([Entrar al módulo permitido / Caso 03])
    S -->|Sesión expira o es revocada| T[Ocultar datos y bloquear acciones / Conservar contexto no sensible]
    T --> E
```

Los tiempos de bloqueo, intentos, recuperación y expiración deben acordarse. La recuperación no debe revelar si una cuenta existe. Una sesión revocada debe perder acceso aunque la pantalla permanezca abierta.

## 03 · Permisos y datos personales — PROPUESTO

```mermaid
flowchart TD
    A([Solicitar pantalla, dato o acción]) --> B[Servidor verifica sesión y permiso específico]
    B --> C{Acceso permitido?}
    C -->|No| D[Denegar / Registrar intento / Ofrecer módulo permitido]
    D --> E([Sin cambios])
    C -->|Sí| F{Tipo de operación}
    F -->|Consulta agregada| G[Entregar métricas sin identificadores personales]
    F -->|Datos de un caso| H[Mostrar solo datos necesarios y autorizados]
    H --> I{Solicita revelar contacto?}
    I -->|Sí| J[Verificar necesidad, permiso y registrar acceso]
    I -->|No| K[Continuar consulta]
    J --> K
    F -->|Modificación| L{Requiere aprobación adicional?}
    L -->|Sí| M[Enviar a responsable autorizado / Estado pendiente]
    M --> N{Aprobada?}
    N -->|No| O[Informar rechazo y motivo]
    N -->|Sí| P[Revalidar permiso, estado y vigencia]
    L -->|No| P
    P --> Q[Ejecutar cambio y guardar trazabilidad]
    G --> R([Consulta terminada])
    K --> R
    O --> E
    Q --> S([Cambio confirmado])
```

Permisos objetivo: Soporte consulta y atiende casos; Análisis consulta agregados; Admin autoriza participantes y administra accesos. Las acciones excepcionales necesitan permisos propios. La propuesta administrativa reserva las altas a Admin, pero el prototipo también permite aprobarlas a Soporte. En pedidos e incidentes, el código recibe el perfil pero no bloquea las modificaciones para Análisis. Estas diferencias deben resolverse antes de considerar válido el flujo de permisos.

## 04 · Búsqueda y selección de pedidos — MIXTO

```mermaid
flowchart TD
    A([Abrir Triage o Monitoreo]) --> B[Ver conteos por criticidad]
    B --> C[Filtrar por criticidad y zona]
    C --> D[Buscar por ID, comercio, cliente o repartidor]
    D --> E[Ordenar por criticidad, demora, hora o zona]
    E --> F{Hay coincidencias?}
    F -->|No| G[PROPUESTO: mostrar sin resultados y limpiar filtros]
    G --> C
    F -->|Sí| H[Seleccionar pedido]
    H --> I[Consultar estado, ETA, participantes, montos e historial]
    I --> J{Qué necesita el operador?}
    J -->|Solo seguimiento| K[Volver a la cola]
    K --> C
    J -->|Atender problema| L[Abrir panel de resolución]
    L --> M{Elegir acción}
    M -->|Entender| I
    M -->|Contactar| N([Caso 07])
    M -->|Avisar demora| O([Caso 08])
    M -->|Reasignar| P([Caso 09])
    M -->|Resolver o reabrir| Q([Caso 10])
```

**Actual:** filtra y ordena datos locales. Por criticidad, prioriza críticos y luego la mayor demora. Los contadores representan todos los pedidos, no solo los filtrados. El detalle seleccionado puede seguir visible aunque el pedido quede fuera de los filtros; se propone limpiar o actualizar la selección para evitar actuar sobre otro resultado. Los estados `entregado` y `cancelado` existen en el modelo, pero no hay una acción general para llevar el pedido a esos estados.

## 05 · Pedido sin problemas — PROPUESTO / CONTEXTO EXTERNO

```mermaid
flowchart TD
    A([Cliente inicia pedido en app externa]) --> B[Validar dirección, cobertura, comercio y disponibilidad]
    B --> C{Datos y oferta válidos?}
    C -->|No| D[Corregir dirección, productos u horario antes de continuar]
    D --> B
    C -->|Sí| E[Confirmar total y medio de pago]
    E --> F{Pago o autorización confirmados según modelo?}
    F -->|No| G[Consultar resultado antes de repetir / Caso 12]
    F -->|Sí| H[Crear pedido una sola vez y notificar al comercio]
    H --> I{Comercio acepta?}
    I -->|No o sin respuesta| J([Contingencia y eventual cancelación / Caso 12])
    I -->|Sí| K[Preparar pedido y buscar repartidor]
    K --> L{Pedido listo y repartidor confirmado?}
    L -->|No| M([Demora o asignación / Casos 08 y 09])
    L -->|Sí| N[Verificar pedido, retirar y registrar custodia]
    N --> O[Repartidor en ruta / Admin observa seguimiento]
    O --> P{Entrega sin impedimentos?}
    P -->|No| Q([Entrega fallida / Caso 11])
    P -->|Sí| R[Confirmar entrega con evidencia o PIN si corresponde]
    R --> S[Guardar estado entregado y confirmación de pago según modelo]
    S --> T([Pedido completado / Disponible para historial y métricas])
```

Este diagrama conecta la administración con la operación completa. El momento de autorización o captura del pago, la asignación paralela a cocina y la prueba de entrega requieren validación con las apps y servicios reales. No se autoriza que soporte confirme manualmente una entrega ni omita un PIN. Resolver un incidente no equivale a entregar el pedido.

## 06 · Flujo feliz de soporte — PROPUESTO

```mermaid
flowchart TD
    A([Operador autorizado entra a Triage]) --> B[Seleccionar pedido en riesgo o crítico]
    B --> C[Verificar diagnóstico, tiempos e historial actualizado]
    C --> D[Buscar incidente vinculado / Evitar caso duplicado]
    D --> E[Tomar o asignar responsable del caso]
    E --> F[Contactar al participante necesario y registrar resultado]
    F --> G[Aplicar solución permitida / Obtener autorización si corresponde]
    G --> H[Comprobar resultado operativo]
    H --> I{Problema resuelto?}
    I -->|No| J[Seguir atención o escalar con antecedentes]
    J --> F
    I -->|Sí| K[Registrar solución, evidencia y comunicación a afectados]
    K --> L[Guardar incidente resuelto y actualizar su vínculo con el pedido]
    L --> M[Confirmar cierre según política de seguimiento]
    M --> N[Pedido sigue su ciclo hasta entrega o cancelación confirmada]
    N --> O([Historial coherente y atención terminada])
```

Actualmente no existe creación de incidentes desde la interfaz, toma de caso, asignación de responsable ni escalamiento persistido. Se muestran incidentes precargados. Este es el recorrido objetivo completo, no una descripción de funciones ya terminadas.

## 07 · Contacto y comunicaciones — MIXTO

```mermaid
flowchart TD
    A([Abrir Contactar o comunicación del incidente]) --> B[Elegir cliente, repartidor o comercio]
    B --> C[Elegir llamada, WhatsApp, push o correo]
    C --> D[Realizar contacto por el canal disponible]
    D --> E{Resultado real del contacto?}
    E -->|Respondió| F[Registrar acuerdo, resumen y próximos pasos]
    E -->|No respondió| G[Registrar intento y próxima gestión / Mantener caso pendiente]
    E -->|Canal falla o contacto inválido| H[Registrar fallo / Probar otro canal autorizado]
    H --> C
    F --> I{Resumen completo?}
    G --> I
    I -->|No| J[Corregir antes de guardar]
    J --> F
    I -->|Sí| K[Guardar comunicación y auditoría]
    K --> L{Origen del registro}
    L -->|Panel del pedido| M[ACTUAL: agregar evento al historial del pedido]
    L -->|Módulo Incidentes| N[ACTUAL: agregar comunicación al incidente]
    M --> O([Volver al diagnóstico])
    N --> O
```

**Actual:** solo registra una descripción; no llama ni envía mensajes. En el panel del pedido, un resumen vacío muestra una alerta; en Incidentes, la acción vacía retorna sin aviso. Los registros de ambas pantallas no se sincronizan entre sí. Las ramas de entrega del mensaje, número inválido, reintento y próximo contacto son propuestas. Si no existe repartidor, no debe ofrecerse como destinatario real.

## 08 · Demoras, ETA y notificación — MIXTO

```mermaid
flowchart TD
    A([Pedido atrasado o en riesgo]) --> B[Verificar marcas de tiempo, GPS y contexto]
    B --> C{Causa principal}
    C -->|Cocina saturada| D[Confirmar tiempo restante con comercio]
    C -->|Sin repartidor| E([Asignación / Caso 09])
    C -->|Tránsito u obras| F[Confirmar ruta segura y alternativa]
    C -->|Datos atrasados| G[Verificar estado real antes de intervenir]
    D --> H[Calcular ETA usando datos confirmados]
    F --> H
    G --> H
    H --> I{Entrega todavía viable?}
    I -->|No| J([Escalar alternativa o cancelación / Caso 12])
    I -->|Sí| K[Preparar aviso con nueva estimación]
    K --> L{Canal confirma envío?}
    L -->|No| M[Guardar fallo y usar canal alternativo]
    M --> K
    L -->|Sí| N[Registrar aviso y ETA / Mantener seguimiento]
    N --> O{Recupera avance?}
    O -->|Sí| P([Continuar pedido / Caso 05])
    O -->|No| Q[Reevaluar causa, prioridad y escalamiento]
    Q --> B
```

**Actual:** el formulario permite seleccionar minutos y mensaje. Al confirmar, suma minutos al atraso, fija siempre la ETA en `14:45`, agrega historial y auditoría y muestra éxito. No hay cálculo horario real, validación del mensaje vacío, confirmación de envío ni recálculo automático de criticidad. Las verificaciones del diagrama son propuestas; los umbrales deben acordarse, no deducirse de los ejemplos simulados.

## 09 · Asignación y reasignación — MIXTO

```mermaid
flowchart TD
    A([Pedido sin repartidor o repartidor impedido]) --> B[Verificar estado actual y ubicación del pedido]
    B --> C{Permiso y etapa permiten cambio?}
    C -->|No| D[Escalar a responsable / No modificar asignación]
    C -->|Sí| E{Pedido ya retirado?}
    E -->|Sí| F[Definir transferencia segura y registrar custodia]
    E -->|No| G[Buscar repartidores elegibles]
    F --> G
    G --> H{Hay disponibilidad?}
    H -->|No| I[Ampliar búsqueda o esperar dentro de política]
    I --> J{Se agotó el plazo acordado?}
    J -->|No| G
    J -->|Sí| K([Informar y evaluar cancelación / Caso 12])
    H -->|Sí| L[Seleccionar candidato y registrar motivo]
    L --> M{Acepta y sigue disponible?}
    M -->|No o expira| G
    M -->|Sí| N[Confirmar cambio único / Liberar asignación anterior]
    N --> O[Actualizar ETA, historial y comunicación]
    O --> P([Monitorear retiro o continuación de entrega])
```

**Actual:** ofrece tres candidatos fijos, selecciona uno por defecto, cambia inmediatamente el repartidor y deja la criticidad en advertencia. No valida motivo vacío, disponibilidad, aceptación, distancia ni custodia; tampoco cambia el estado del pedido ni confirma una asignación externa. Los permisos de esta acción siguen pendientes en la propuesta funcional.

## 10 · Resolución, cierre y reapertura de incidentes — MIXTO

```mermaid
flowchart TD
    A([Abrir Gestión de Incidentes]) --> B[Buscar por ID, pedido, título o responsable / Filtrar estado]
    B --> C{Existe el caso buscado?}
    C -->|No| D[PROPUESTO: revisar filtros y registrar nuevo caso sin duplicarlo]
    D --> B
    C -->|Sí| E[Leer antecedentes, comunicaciones y evidencia disponible]
    E --> F{Estado del caso}
    F -->|Abierto o en atención| G[Atender y registrar comunicaciones / Caso 07]
    G --> H{Problema resuelto?}
    H -->|No| I[PROPUESTO: mantener atención, seguimiento o escalamiento]
    I --> G
    H -->|Sí| J[Ingresar código, resumen de solución y canal informado]
    J --> K{Resumen no vacío?}
    K -->|No| J
    K -->|Sí| L[ACTUAL: estado resuelto / Guardar resolución y auditoría]
    L --> M[PROPUESTO: comprobar vínculo con pedido y cierre definitivo]
    F -->|Resuelto| N{Se reporta problema nuevo o persistente?}
    M --> N
    N -->|No| O([Atención finalizada])
    N -->|Sí| P[Solicitar motivo obligatorio de reapertura]
    P --> Q{Motivo no vacío?}
    Q -->|No| P
    Q -->|Sí| R[ACTUAL: en atención / Agregar historial de reapertura y auditoría]
    R --> G
```

**Dos rutas actuales con resultados distintos:**

| Acción | Desde el panel del pedido | Desde Gestión de Incidentes |
|---|---|---|
| Resolver | Cambia pedido a `en_ruta`, criticidad nominal y agrega historial | Cambia incidente a `resuelto` y guarda resolución |
| Validación | No exige resumen no vacío | Exige resumen no vacío |
| Reabrir | Exige motivo y vuelve crítica la clasificación del pedido | Exige motivo y cambia incidente a `en_atencion` |
| Sincronización | No modifica el objeto del incidente | No modifica el objeto del pedido |

El panel del pedido puede devolver un pedido entregado o cancelado a `en_ruta`; no existe protección de estado. Además usa un incidente de respaldo fijo si no hay vínculo. El estado `cerrado` está definido en el tipo, pero el botón de resolución guarda `resuelto`; no hay una transición de cierre definitivo implementada. Los textos de éxito no deben usarse como evidencia de sincronización o cierre.

## 11 · Entrega fallida, dirección y PIN — PROPUESTO

```mermaid
flowchart TD
    A([Repartidor llega o reporta impedimento]) --> B{Tipo de problema}
    B -->|Accidente, amenaza o robo| C[Priorizar seguridad / Detener entrega y activar protocolo acordado]
    C --> D[Escalar operación y registrar hechos cuando sea seguro]
    B -->|Dirección incorrecta o acceso bloqueado| E[Contactar cliente / Validar destino y acceso seguro]
    B -->|Cliente no responde| F[Registrar intentos y aplicar espera acordada]
    B -->|PIN inválido o no disponible| G[Verificar pedido e identidad por procedimiento autorizado]
    B -->|Cliente niega recepción| H[Preservar prueba de entrega y abrir disputa]
    E --> I{Solución permitida y cliente localizado?}
    F --> I
    G --> J{Validación legítima obtenida?}
    J -->|Sí| K[Continuar entrega con prueba válida]
    J -->|No| L[No confirmar entrega / Escalar excepción]
    I -->|Sí| K
    I -->|No| L
    K --> M{Recepción confirmada?}
    M -->|Sí| N([Registrar entregado en sistema de origen / Caso 05])
    M -->|No| L
    H --> O[Investigar con cliente, repartidor y evidencia]
    O --> P{Disputa resuelta?}
    P -->|No| Q[Pendiente de investigación con responsable]
    P -->|Sí| R[Registrar resultado e informar / Caso 10 o 12]
    L --> S[Definir retorno, reintento o cancelación según política]
    D --> S
    S --> T([Guardar resultado real / Mantener caso hasta resolución])
```

Se deben acordar espera, intentos de contacto, tratamiento del alimento, cambio de dirección, cobertura, custodia y excepciones de entrega. El prototipo solo muestra `pinRequired`; no valida PIN ni recibe una prueba real de entrega. No se presupone que soporte pueda omitir esa verificación.

## 12 · Pedido incorrecto, cobro, cancelación y reembolso — PROPUESTO

```mermaid
flowchart TD
    A([Cliente, comercio o soporte detecta problema]) --> B{Problema}
    B -->|Producto faltante, dañado o incorrecto| C[Recopilar detalle y evidencia / Verificar con comercio]
    B -->|Cobro duplicado o monto incorrecto| D[Consultar transacción y referencia en pasarela]
    B -->|Pago rechazado o resultado incierto| D
    B -->|Comercio cerrado, sin stock o rechazo| E[Confirmar imposibilidad de preparar]
    B -->|Cliente solicita cancelar| F[Verificar identidad, etapa y política aplicable]
    C --> G{Solución viable y aceptada?}
    G -->|Reposición autorizada| H[Coordinar reposición y seguimiento]
    H --> I{Cumplida?}
    I -->|Sí| J([Comunicar y resolver incidente / Caso 10])
    I -->|No| K[Evaluar compensación o reembolso según política]
    G -->|No| K
    D --> L{Resultado de transacción confirmado?}
    L -->|No| M[Pendiente de conciliación / Evitar nuevo cobro o devolución duplicados]
    M --> D
    L -->|Sí| N[Determinar corrección necesaria según estado financiero]
    E --> O[Evaluar cancelación autorizada]
    F --> O
    O --> P{Procede cancelar?}
    P -->|No| Q[Informar motivo / Continuar operación o escalar disputa]
    P -->|Sí| R[Confirmar cancelación / Liberar recursos / Notificar participantes]
    R --> N
    N --> S{Corresponde devolver dinero?}
    S -->|No| J
    S -->|Sí| K
    K --> T[Solicitar aprobación con monto, motivo y referencia]
    T --> U{Aprobada por persona distinta de quien ejecuta?}
    U -->|No| V[Rechazar o mantener pendiente / Informar resultado]
    U -->|Sí| W[Ejecutar por proceso externo autorizado una sola vez]
    W --> X{Resultado confirmado?}
    X -->|No o incierto| Y[Consultar estado / Conciliar antes de reintentar]
    Y --> X
    X -->|Sí| Z[Guardar referencia, importe, resultado y auditoría]
    Z --> J
```

No hay cancelaciones, reembolsos, reposiciones ni ejecución de pagos implementados. Estos permisos y políticas están pendientes. La separación entre aprobación y ejecución de reembolsos procede de la propuesta administrativa; no debe eludirse cambiando de perfil. Las liquidaciones, conciliación automática y contracargos quedan fuera de la primera versión: las disputas financieras se derivan al proceso externo con seguimiento.

## 13 · Alta y validación de participantes — MIXTO

```mermaid
flowchart TD
    A([Abrir Comercios y Repartidores]) --> B[Filtrar por tipo, estado y buscar nombre, RUT o zona]
    B --> C{Participante encontrado?}
    C -->|No| D[Revisar filtros / PROPUESTO: derivar alta administrativa]
    D --> B
    C -->|Sí| E[Consultar ficha y documentos]
    E --> F{Está en revisión?}
    F -->|No| G([Consultar activo o gestionar suspensión / Caso 14])
    F -->|Sí| H[PROPUESTO: verificar identidad, documentos, vigencia y cuenta]
    H --> I{Antecedentes completos y válidos?}
    I -->|No| J[Solicitar corrección / Mantener en revisión / Registrar observación]
    J --> H
    I -->|Sí| K{Admin autoriza alta?}
    K -->|No| L[Pendiente de autorización o rechazo fundamentado]
    K -->|Sí| M[Activar y registrar decisión]
    M --> N([Participante habilitado / Confirmar integración operativa])
```

**Actual:** al aprobar, Soporte o Admin convierten todos los documentos a `validado` y el participante a `activo`, incluso si había documentos pendientes o rechazados. Análisis recibe una alerta de solo lectura. No hay formulario de alta, carga documental, rechazo administrativo, verificación de identidad o vencimientos ni validación bancaria real. El flujo propuesto impide aprobar mientras falten requisitos y reserva la autorización a Admin.

## 14 · Suspensión y reactivación — MIXTO

```mermaid
flowchart TD
    A([Revisar participante]) --> B{Acción solicitada}
    B -->|Suspender| C{Perfil Admin?}
    C -->|No| D[ACTUAL: bloquear / Soporte debe recopilar antecedentes]
    C -->|Sí| E[Ingresar motivo de suspensión]
    E --> F{Motivo no vacío?}
    F -->|No| E
    F -->|Sí| G[PROPUESTO: revisar pedidos activos e impacto]
    G --> H[Confirmar suspensión y plan para pedidos afectados]
    H --> I[ACTUAL: estado suspendido, criticidad crítica y auditoría]
    I --> J[PROPUESTO: bloquear nuevas operaciones y notificar]
    B -->|Reactivar| K{Perfil Admin?}
    K -->|No| D
    K -->|Sí| L[PROPUESTO: comprobar corrección y documentos vigentes]
    L --> M{Causa subsanada?}
    M -->|No| N[Conservar suspensión / Solicitar regularización]
    N --> L
    M -->|Sí| O[ACTUAL: activo, nominal, quitar motivo y registrar auditoría]
    O --> P[PROPUESTO: restaurar operación y notificar]
    J --> Q([Consultar resultado y pedidos afectados])
    P --> Q
    E -->|Cancelar formulario| R([Salir sin suspender])
```

Los cambios actuales afectan solo la ficha local, no desconectan un participante de una red real ni gestionan sus pedidos. Reactivar no comprueba la regularización ni pide un motivo nuevo; usa un texto fijo. El código autoriza al abrir suspensión, pero no vuelve a validar el perfil en la confirmación: cambiar de perfil con el formulario abierto debe contemplarse como caso de permisos.

## 15 · Métricas, dinero y exportación — MIXTO

```mermaid
flowchart TD
    A([Abrir Métricas y Dinero]) --> B[Seleccionar período y zona disponibles]
    B --> C[PROPUESTO: consultar datos agregados autorizados]
    C --> D{Consulta correcta?}
    D -->|No| E[Mostrar error y reintentar / Identificar última actualización]
    E --> C
    D -->|Sí| F{Hay datos?}
    F -->|No| G[Mostrar sin datos / Cambiar filtros]
    G --> B
    F -->|Sí| H[Separar ventas del comercio, ingresos de FlashDrop y montos pendientes]
    H --> I[Consultar pedidos, tiempos, incidentes y resultados por zona]
    I --> J{Solicita CSV?}
    J -->|No| K([Fin de consulta])
    J -->|Sí| L[PROPUESTO: generar archivo con mismos filtros y sin datos personales]
    L --> M{Archivo generado y descarga iniciada?}
    M -->|No| N[Informar fallo / Reintentar sin afirmar éxito]
    N --> L
    M -->|Sí| O([Confirmar exportación])
```

**Actual:** los valores están escritos en el componente; los filtros no recalculan indicadores. Exportar CSV solo muestra un mensaje, sin generar un archivo. El módulo es de consulta; no ejecuta transferencias. Las fórmulas de comisiones, impuestos, propinas, descuentos y reembolsos deben acordarse para evitar confundir venta bruta con ingreso de la plataforma.

## 16 · Personal, accesos y auditoría — MIXTO

```mermaid
flowchart TD
    A([Abrir Personal y Auditoría]) --> B{Qué necesita hacer?}
    B -->|Consultar historial| C[Buscar por autor, acción, entidad o motivo]
    C --> D[Revisar trazabilidad disponible]
    B -->|Asignar perfil| E[Ingresar colaborador, correo, perfil y motivo]
    E --> F{Perfil actual es Admin?}
    F -->|No| G[ACTUAL: denegar asignación]
    F -->|Sí| H{Nombre y motivo completos?}
    H -->|No| E
    H -->|Sí| I[PROPUESTO: validar cuenta, correo, alcance y conflictos de funciones]
    I --> J{Asignación válida?}
    J -->|No| K[Informar duplicado, dato inválido o permiso incompatible]
    K --> E
    J -->|Sí| L[PROPUESTO: guardar acceso real y registrar resultado]
    L --> M([Confirmar perfil efectivo])
    B -->|Revocar acceso| N[PROPUESTO: validar autorización y cuenta objetivo]
    N --> O[Revocar permisos y sesiones activas / Registrar motivo]
    O --> P([Acceso retirado])
    B -->|Auditar tokens| Q[ACTUAL: mostrar mensaje fijo de verificación]
    Q --> R[PROPUESTO: verificar sesiones reales y reportar anomalías]
    D --> S{Integridad inconsistente?}
    S -->|Sí| T[PROPUESTO: preservar evidencia y escalar / No declarar verificado]
    S -->|No| U([Fin de revisión])
```

**Actual:** asignar perfil únicamente agrega una entrada de auditoría y muestra éxito; no crea usuarios ni modifica accesos reales. Solo exige nombre y motivo; el correo puede estar vacío. La auditoría se mantiene en memoria, no es inmutable y usa un identificador aleatorio con apariencia de hash, no un cálculo SHA-256. Consultar historial y auditar tokens no está restringido por perfil.

## 17 · Fallos técnicos, concurrencia y salida — PROPUESTO

```mermaid
flowchart TD
    A([Usuario consulta o confirma una acción]) --> B{Sesión y permiso vigentes?}
    B -->|No| C[Bloquear acción y volver a autenticación / Caso 02]
    B -->|Sí| D{Datos completos y versión actual?}
    D -->|No: datos inválidos| E[Mostrar campos por corregir / Conservar formulario]
    E --> A
    D -->|No: otro operador modificó el caso| F[Recargar cambios y pedir revisión antes de confirmar]
    F --> A
    D -->|Sí| G[Enviar operación con identificador único / Bloquear doble envío]
    G --> H{Resultado}
    H -->|Éxito confirmado| I[Guardar cambio y auditoría asociados / Actualizar pantallas]
    H -->|Error confirmado| J[No mostrar éxito / Conservar contexto y ofrecer reintento]
    H -->|Sin respuesta o conexión perdida| K[Marcar resultado pendiente y consultar por identificador]
    K --> L{Operación aplicada?}
    L -->|Sí| I
    L -->|No| J
    L -->|Desconocido| M[Escalar y conciliar / Evitar repetir la operación]
    J --> A
    I --> N{Usuario continúa?}
    N -->|Sí| A
    N -->|No| O{Hay cambios sin guardar?}
    O -->|Sí| P[Ofrecer guardar, descartar o volver]
    P -->|Volver| A
    P -->|Guardar| A
    P -->|Descartar| Q[Cerrar sesión y revocar token]
    O -->|No| Q
    Q --> R([Ocultar datos y volver al ingreso])
```

En producción, el cambio y su trazabilidad deben guardarse de manera coherente. Si un efecto externo ocurrió pero falla el registro local, conservar un resultado pendiente y conciliar; no fingir éxito ni repetir ciegamente el efecto. Estos controles no están implementados en el prototipo. El mismo tratamiento aplica a servidor caído, desconexión, respuesta inválida, límite de solicitudes, actualización de permisos y eventos duplicados o fuera de orden.

## Catálogo de contingencias para revisión y QA

Estos escenarios amplían las ramas de los diagramas. **Son resultados esperados propuestos**, salvo donde se indica una conducta actual. Las políticas de negocio pendientes no quedan aprobadas por aparecer aquí.

| ID | Caso | Situación | Resultado esperado |
|---|---|---|---|
| C01 | 02 | La app no carga o una versión deja de ser compatible | Error visible y recarga controlada sin perder una operación confirmada |
| C02 | 02 | Credenciales incorrectas | Denegar sin revelar existencia de cuenta |
| C03 | 02 | Muchos intentos fallidos | Aplicar bloqueo temporal según política y registrar |
| C04 | 02 | Cuenta desactivada o sin rol | Denegar acceso aunque las credenciales sean correctas |
| C05 | 02 | Segundo factor incorrecto, expirado o perdido | Reintento o recuperación con verificación |
| C06 | 02 | Enlace de recuperación usado o vencido | Rechazar y permitir solicitar otro |
| C07 | 02 | Sesión expirada mientras se llena un formulario | Bloquear envío; recuperar contexto no sensible tras autenticar |
| C08 | 02 | Cuenta revocada con sesión abierta | Invalidar acceso en servidor y ocultar información |
| C09 | 03 | Análisis intenta modificar un pedido o incidente | Denegar en interfaz y servidor; hoy falta el control |
| C10 | 03 | Usuario llama directamente una operación sin permiso | Servidor deniega; ocultar botones no basta |
| C11 | 03 | Se cambia de perfil con un modal abierto | Revalidar al confirmar; impedir uso de autorización anterior |
| C12 | 03 | Exportación o consulta revela datos personales innecesarios | Aplicar alcance de datos por función |
| C13 | 04 | Búsqueda sin resultados | Mostrar estado vacío y permitir limpiar filtros |
| C14 | 04 | Pedido seleccionado queda fuera del filtro | Actualizar selección o informar claramente que está fuera |
| C15 | 04 | Registro eliminado o ya no accesible | Cerrar detalle y actualizar listado |
| C16 | 04 | Listados vacíos de pedidos, incidentes o participantes | No romper interfaz ni mostrar registros de respaldo incorrectos |
| C17 | 04 | Telemetría antigua o GPS sin señal | Mostrar antigüedad; confirmar estado antes de intervenir |
| C18 | 05 | Dirección fuera de cobertura o comercio cerrado | Impedir pedido nuevo o gestionar contingencia del existente |
| C19 | 05 | Pago aprobado pero respuesta de creación perdida | Consultar referencia; no crear pedido o cobro duplicados |
| C20 | 05 | Comercio rechaza o no responde | Escalar y resolver cancelación/corrección de pago |
| C21 | 08 | Cocina saturada o tiempo de preparación excedido | Confirmar ETA, informar y seguir hasta recuperación |
| C22 | 08 | ETA imposible, negativa o de otro día | Rechazar cálculo y usar fechas y zona horaria consistentes |
| C23 | 08 | Accidente vial, obras, lluvia o zona inaccesible | Evaluar ruta segura, demora o interrupción |
| C24 | 09 | Ningún repartidor disponible | Búsqueda limitada por política y salida explícita al agotarse plazo |
| C25 | 09 | Repartidor rechaza, expira o deja de estar disponible | Buscar otro sin confirmar asignación ficticia |
| C26 | 09 | Dos operadores asignan al mismo tiempo | Confirmar una sola versión y avisar conflicto al otro |
| C27 | 09 | Reasignar pedido ya retirado | Resolver custodia y entrega del paquete antes de cambiar |
| C28 | 09 | Candidato suspendido, vehículo no elegible o fuera de alcance | Excluirlo de asignación |
| C29 | 07 | Contacto vacío, inválido o repartidor inexistente | Corregir o elegir destinatario válido |
| C30 | 07 | Cliente, repartidor o comercio no responde | Registrar intento; mantener caso pendiente y seguimiento |
| C31 | 07 | WhatsApp, push, correo o llamada fallan | No marcar comunicado; registrar fallo y canal alternativo |
| C32 | 07 | Operador intenta guardar comunicación sin resumen | Bloquear con mensaje útil; hoy Incidentes retorna sin aviso |
| C33 | 10 | Reporte duplicado del mismo problema | Vincular al caso existente preservando evidencias |
| C34 | 10 | No hay responsable o atención dentro del objetivo | Asignar o escalar con alerta según prioridad |
| C35 | 10 | Resolver sin resumen, evidencia necesaria o comunicación | Exigir requisitos de cierre acordados |
| C36 | 10 | Resolver incidente de pedido entregado o cancelado | Conservar estado terminal del pedido |
| C37 | 10 | Resolver en una pantalla y revisar en otra | Mantener pedido e incidente coherentes |
| C38 | 10 | Reabrir sin motivo o reabrir repetidamente | Exigir motivo y conservar historial de todas las reaperturas |
| C39 | 10 | Caso sin pedido o participante válido | Verificar vínculo; no usar identificador fijo de otro caso |
| C40 | 10 | Evidencia faltante, corrupta, demasiado grande o inaccesible | Informar, conservar caso y solicitar alternativa válida |
| C41 | 11 | Dirección errónea, edificio cerrado o citófono sin respuesta | Validar destino y acceso; esperar según política |
| C42 | 11 | Cliente ausente después de espera e intentos | Registrar evidencia; definir retorno, reintento o cancelación |
| C43 | 11 | PIN inválido, agotado o imposible de obtener | No confirmar entrega; derivar procedimiento autorizado |
| C44 | 11 | Cliente niega recepción pese a prueba de entrega | Abrir disputa, preservar prueba e investigar |
| C45 | 11 | Robo, accidente, agresión o riesgo de seguridad | Priorizar seguridad y detener entrega según protocolo |
| C46 | 11 | Repartidor marca entrega sin conexión | Mantener confirmación pendiente hasta validación del servidor |
| C47 | 12 | Faltante, sustitución no autorizada o pedido equivocado | Investigar y acordar reposición o compensación autorizada |
| C48 | 12 | Derrame, mal estado o problema alimentario | Preservar antecedentes y derivar protocolo específico |
| C49 | 12 | Cobro duplicado, monto incorrecto o propina mal atribuida | Revisar referencias y corregir mediante proceso financiero |
| C50 | 12 | Pasarela sin respuesta o pago pendiente | Consultar resultado antes de repetir cobro |
| C51 | 12 | Cancelación durante preparación, retiro o ruta | Evaluar etapa, custodia, costos y permisos; no asumir aprobación |
| C52 | 12 | Cancelación y entrega ocurren al mismo tiempo | Resolver según estado confirmado y registrar conflicto |
| C53 | 12 | Reembolso parcial o total requiere autorización | Separar aprobación y ejecución; guardar monto y referencia |
| C54 | 12 | Reembolso rechazado o con resultado incierto | Informar o conciliar; no ejecutar de nuevo sin verificación |
| C55 | 12 | Contracargo o disputa bancaria | Derivar al proceso financiero externo con responsable |
| C56 | 13 | Documentos faltantes, rechazados o vencidos | Mantener en revisión y pedir regularización |
| C57 | 13 | RUT, identidad, participante o cuenta bancaria duplicados | Detener alta y revisar coincidencia |
| C58 | 13 | Datos bancarios no verificables | No habilitar como si estuvieran validados |
| C59 | 13 | Soporte intenta autorizar alta reservada a Admin | Derivar autorización; hoy el prototipo permite aprobar |
| C60 | 14 | Suspender sin motivo | Bloquear hasta ingresarlo |
| C61 | 14 | Suspender a quien tiene pedidos activos | Definir continuidad o reasignación y evitar nuevos pedidos |
| C62 | 14 | Reactivar sin resolver causa ni renovar documentos | Mantener suspensión y registrar observación |
| C63 | 15 | Filtros sin datos o período inválido | Mostrar vacío o validación; no reutilizar valores de otro filtro |
| C64 | 15 | Indicadores desactualizados o inconsistentes | Mostrar corte de datos y derivar revisión de fuentes |
| C65 | 15 | Exportación falla, está vacía o no inicia descarga | Informar estado real; no mostrar éxito ficticio |
| C66 | 15 | Venta bruta incluye propinas o ingresos ajenos | Separar conceptos según definición contable validada |
| C67 | 16 | Correo inválido, usuario duplicado o perfil incompatible | Corregir antes de conceder acceso real |
| C68 | 16 | Retiro de empleado o cambio de responsabilidades | Revocar accesos y sesiones; registrar motivo |
| C69 | 16 | Intento de editar o eliminar auditoría desde la app | Denegar y preservar trazabilidad |
| C70 | 16 | Integridad de auditoría no verificable | No declarar cadena verificada; investigar inconsistencia |
| C71 | 17 | Doble clic, reenvío o reconexión duplica una operación | Identificador único y ejecución única |
| C72 | 17 | Otro operador modificó el registro | Mostrar versión nueva antes de confirmar |
| C73 | 17 | Operación aplicada pero confirmación perdida | Consultar resultado y conciliar, sin repetir ciegamente |
| C74 | 17 | Cambio guardado pero auditoría falla | Resolver consistencia y no declarar operación completa sin trazabilidad |
| C75 | 17 | Servidor caído, error de red o respuesta inválida | Mostrar error recuperable y contexto conservado |
| C76 | 17 | Eventos duplicados o fuera de orden | Deducir estado por versión/evento; no retroceder un estado terminal |
| C77 | 17 | Cerrar, recargar o navegar con cambios sin guardar | Ofrecer guardar, descartar o continuar cuando sea posible |
| C78 | 03 | Solicitud de acceso, rectificación o supresión de datos | Registrar y derivar al responsable definido sin prometer ejecución automática |

## Decisiones necesarias para cerrar el diseño

1. Aprobar la matriz de permisos: altas, reasignaciones, cancelaciones, confirmación excepcional de entrega y reembolsos. Resolver diferencias entre propuesta e interfaz.
2. Definir estados y transiciones de pedido e incidente; decidir si `resuelto` y `cerrado` son etapas distintas, y cómo sincronizar los registros.
3. Acordar umbrales de criticidad, tiempos de atención, plazos de espera y escalamiento, sin convertir los ejemplos de datos en reglas.
4. Validar con los sistemas de origen el ciclo de pago, aceptación del comercio, asignación, prueba de entrega y eventos de actualización.
5. Definir criterios documentales y de suspensión, continuidad de pedidos activos y condiciones de reactivación.
6. Acordar responsables de cancelación, reposición, reembolso, conciliación y contracargos; mantener los procesos externos identificados.
7. Implementar persistencia, autenticación, autorización en servidor, trazabilidad verificable y manejo de concurrencia antes de considerar estos recorridos listos para producción.

## Fuentes locales para mantener los diagramas

| Fuente | Qué respalda |
|---|---|
| `flashdrop-admin/src/main.tsx` y `src/App.tsx` | Inicio directo, rol inicial, pestaña inicial, estado local, refresco simulado y actualización separada de entidades |
| `src/components/Sidebar.tsx` y `Header.tsx` | Navegación, selector de perfiles y controles globales |
| `src/components/OrderTriageView.tsx` y `CriticalitySemaphoreBar.tsx` | Búsqueda, filtros, orden y apertura del panel |
| `src/components/SupportResolutionModal.tsx` | Contacto, reasignación, demora, resolución y reapertura desde pedido |
| `src/components/IncidentsView.tsx` | Comunicaciones, resolución y reapertura del incidente |
| `src/components/ParticipantsView.tsx` | Validación, activación, suspensión y reactivación |
| `src/components/MetricsView.tsx` | Indicadores fijos y exportación simulada |
| `src/components/AuditPersonnelView.tsx` y `src/App.tsx` | Asignación simulada, búsqueda de auditoría y generación aleatoria del identificador |
| `src/types/index.ts` y `src/data/mockData.ts` | Estados, estructuras y ejemplos de contingencias; no constituyen reglas aprobadas |
| `create_flashdrop_doc.py` y `revise_flashdrop_doc.py` | Propuestas funcionales, separación de responsabilidades, seguridad y asuntos pendientes |
