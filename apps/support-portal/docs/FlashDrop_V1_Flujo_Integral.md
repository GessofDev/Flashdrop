# FlashDrop V1 · Flujo integral de operación

Versión funcional consolidada 1.0 · 6 de noviembre de 2026 · Políticas confirmadas en la conversación e integración de pagos pendiente.

Este documento define el producto objetivo desde la apertura de la app hasta la entrega, los reclamos y la conciliación. Complementa `FlashDrop_Flujos_Completos.md`, que analiza el prototipo administrativo. Estos flujos no afirman que las funciones estén implementadas.

**Alcance confirmado por el usuario:** comida de restaurantes, un comercio por pedido, solo pago en línea y repartidores gestionados por FlashDrop.

**Lectura:** C = cliente comprador; M = comercio; R = repartidor; F = FlashDrop. Los rectángulos indican acciones y los rombos decisiones. Las referencias F01–F18 conectan diagramas. D01–D16 identifican decisiones de negocio con su estado en el registro; una recomendación no equivale a una política aprobada. Un caso puede quedar pendiente con responsable y próxima acción; eso no es un cierre exitoso.

**Políticas confirmadas por el usuario:**

- Acceso: explorar sin cuenta; comprar con una cuenta que permite correo o teléfono y verificación por código.
- Dirección confirmada: correcciones menores de hasta 500 metros adicionales de recorrido, sin recargo, dentro de cobertura y autorizadas por soporte; comunicar destino y ETA a R. Cambios mayores se revisan como cancelación, sin cargos nuevos no consentidos.
- Búsqueda de R: 10 minutos desde aceptación de M; una sola extensión de hasta 5 minutos, con aceptación de C y confirmación de que la comida seguirá apta. Máximo absoluto de 15 minutos, sin reiniciar el reloj por cambio de candidato. Si no acepta, no responde o se agota el plazo, cancelar por falla de asignación y devolver todo; F gestiona el costo de M.
- Atraso: desde 15 minutos sobre la hora originalmente confirmada, C puede cancelar sin costo mientras el pedido siga activo. A los 30 minutos de atraso, cancelar automáticamente sin costo, aunque C hubiese elegido esperar. Una entrega ya validada no se cancela por el temporizador. No reiniciar umbrales al recalcular ETA. Imposibilidad, seguridad o búsqueda agotada se atienden antes si corresponde.
- Reclamos por faltantes, productos incorrectos o no recepción: 24 horas desde entrega registrada o cierre del pedido, con revisión humana de excepciones tardías. Riesgos alimentarios y cobros siguen atención separada. Cliente y repartidor disponen de 7 días corridos desde notificación válida de la resolución para apelar; revisa otra persona, con excepciones tardías justificadas.
- El comercio dispone de 5 minutos para aceptar. Si no responde, el pedido expira y se libera o devuelve el pago.
- Falta de stock antes de preparar: cancelar el pedido completo y devolver todo lo cobrado; no ofrecer eliminación de productos ni sustituciones.
- Cancelación voluntaria antes de iniciar preparación, aunque el comercio haya aceptado: sin costo, devolver todo lo cobrado.
- Cancelación voluntaria durante preparación y antes del retiro: cobrar solo comida preparada y comprobada; devolver envío y servicio. Mostrar el importe antes de confirmar.
- Cancelación voluntaria después del retiro: cobrar comida y envío; devolver servicio. Esta regla no se aplica a cancelaciones por fallas del servicio.
- Cliente ausente: esperar 5 minutos desde la llegada válida, realizar 2 intentos de contacto y derivar a soporte. Solo si soporte acredita dirección correcta, espera e intentos y ausencia de fallas del servicio, cobrar comida, envío y servicio. Si hay falla de GPS o comunicación, revisar antes de atribuir la ausencia.
- Faltantes o productos incorrectos confirmados: reembolsar solo los productos afectados al medio de pago original, conservando envío y servicio si el resto se puede consumir. Si el pedido completo queda inutilizable, devolver comida, envío y servicio. Soporte evalúa y deja justificación considerando pedido completamente equivocado, riesgo alimentario o falta de componente esencial que impide consumir lo comprado. No se ofrece reposición en esta V1.
- Entrega presencial con PIN; si hay un problema, Operaciones verifica los antecedentes y Supervisión autoriza la verificación excepcional. Sin entrega sin contacto como modalidad de V1.
- Comida no entregada: soporte decide disposición segura; retorno al comercio solo excepcional, seguro, útil y coordinado. Supervisión decide manualmente cada pago excepcional de traslado en D11/F16.
- Sin propinas en V1: no se solicitan, cobran ni liquidan desde la app.
- Sí se incluyen promociones financiadas por FlashDrop o por comercios: una sola promoción por pedido, solo sobre comida, sin combinar F y M. Cada campaña registra su financiador; una campaña financiada por M requiere su aprobación. Cupón restablecido por cancelación completa debida al servicio y también por reembolso total de pedido entregado inutilizable. Si el cupón venció o terminó la campaña, soporte solicita revisión a administración sin prometer reemplazo equivalente. No se reactiva por reembolso parcial, que devuelve solo lo efectivamente pagado por lo afectado.
- Comercio: FlashDrop adelanta la devolución aprobada, notifica cada ajuste al ocurrir, ofrece 7 días corridos para disputar y concilia ajustes firmes a fin de mes; los disputados siguen en revisión. Sin disputa tras 7 días y con notificación válida, el ajuste queda firme. Si el saldo no alcanza, registrar cuenta por cobrar; administración acuerda pago o arrastre. Administración revisa diariamente la exposición por comercio; no hay pausa automática por monto en V1.
- Pasarela de pago por definir: no está confirmado si admite autorización y captura separadas; D02 sigue pendiente técnico-funcional.
- Soporte en vivo durante toda la operación y hasta resolver el último pedido activo; asuntos financieros no urgentes en horario administrativo.
- Atención al cliente puede aprobar reembolsos claros que cumplen las reglas hasta el saldo efectivamente cobrado del pedido; administración autoriza cortesías adicionales por separado. La pasarela confirma ejecución real.
- Investigación sin evidencia suficiente: mantener pendiente con responsable y fecha de seguimiento. Una cortesía anticipada solo la autoriza administración y no cierra la investigación.
- Pagos excepcionales a R: soporte decide cada caso manualmente, registra importe y motivo y da seguimiento a su ejecución; sin automatizar aprobación ni liquidación en V1.
- Falla atribuida a R: administración revisa manualmente evidencia, escucha a R y decide advertencia, capacitación o suspensión. Sin descuentos automáticos sobre sus pagos; la devolución a C sigue separada.
- Objetivos internos del piloto, de primera atención: seguridad inmediata; pedido activo bloqueado hasta 2 minutos; reclamo posterior hasta 24 horas. Al superar el objetivo, alertar y escalar. No equivalen a plazo de resolución ni a plazo bancario.

## 1. Responsabilidad y criterio de atención

FlashDrop será el punto de contacto propuesto para resolver problemas de pedidos. Hay tres responsabilidades distintas:

| Dimensión | Qué significa | Regla propuesta |
|---|---|---|
| Atención | Quién se hace cargo de resolver y comunicar | FlashDrop administra el caso de principio a fin |
| Causa | Quién originó el incumplimiento | Se determina con hechos, tiempos y custodia; puede ser compartida o indeterminada |
| Costo | Quién financia la devolución y quién absorbe finalmente la pérdida | FlashDrop adelanta la solución aprobada; el costo final se imputa según evidencia y acuerdo |

**Esquema aprobado sobre el comercio:** atender y adelantar devoluciones desde FlashDrop, registrar el ajuste y avisar al comercio en el momento; permitir disputa durante 7 días corridos desde la notificación y cerrar la conciliación monetaria de ajustes firmes a fin de mes. Los disputados siguen en revisión. No esperar al cierre mensual para comunicar por primera vez una falla. Contacto directo inmediato solo si hace falta salvar el pedido, aclarar evidencia, atender seguridad alimentaria o corregir una falla recurrente. Una notificación automática no requiere una llamada.

El cierre mensual es una decisión aprobada para FlashDrop, no una práctica universal. PedidosYa Chile describe cobros y reportes semanales por determinadas devoluciones atribuibles al comercio. Uber Eats contempla ajustes por errores y revisión de disputas. Las fuentes se detallan al final.

**Reglas de diseño propuestas:** no culpar al último participante que tocó el pedido; no descontar automáticamente al repartidor por un reclamo; no confundir cupón de cortesía con devolución de dinero; no esperar la disputa del comercio para ejecutar un reembolso ya aprobado al cliente; no penalizar al cliente si cancela por una falla del servicio.

## 2. Mapa de los diagramas

| Diagrama | Caso |
|---|---|
| F01 | Apertura, cuenta, permisos y dirección |
| F02 | Compra y entrega: flujo feliz |
| F03 | Pago, creación incierta y cobros duplicados |
| F04 | Aceptación, stock, preparación y ausencia del comercio |
| F05 | Asignación, llegada al local y retiro |
| F06 | Demoras, ruta y cambios de dirección |
| F07 | Llegada, cliente ausente, PIN y entrega fallida |
| F08 | Cancelaciones por etapa y por causa |
| F09 | Reclamos después de la entrega y atribución |
| F10 | Accidente, robo, agresión y seguridad alimentaria |
| F11 | Reembolso, falla financiera y contracargo |
| F12 | Ajustes al comercio y conciliación mensual |
| F13 | Alta, suspensión y continuidad operativa |
| F14 | Soporte, fallas técnicas y recuperación |
| F15 | Estados independientes del pedido, pago e incidente |
| F16 | Decisión y ejecución manual de pagos excepcionales a R |
| F17 | Promociones, financiador y recuperación del cupón |
| F18 | Apelación de cliente o repartidor y revisión independiente |

**Permisos de Soporte confirmados.** Atención al cliente aprueba reembolsos claros conforme a política, hasta el saldo reembolsable. Supervisión revisa los disputados. Operaciones verifica los antecedentes cuando falla el PIN y Supervisión autoriza la excepción. Operaciones prepara el pago excepcional al repartidor, Supervisión decide manualmente y Finanzas lo ejecuta. Finanzas concilia los ajustes a comercios. La [matriz de Soporte](FlashDrop_V1_Casos_Uso_Soporte.md) detalla los traspasos.

## F01 · Apertura, cuenta, permisos y dirección

```mermaid
flowchart TD
    A([C abre FlashDrop]) --> B{App y servicio disponibles?}
    B -->|No| C[Mostrar indisponibilidad y reintento; F14]
    B -->|Si| D{Hay pedido activo?}
    D -->|Si| E[Validar sesion y recuperar estado autorizado del servidor]
    E --> F[Mostrar seguimiento y ayuda del pedido]
    D -->|No| G[Explorar oferta con direccion manual o ubicacion]
    G --> H{Permiso de ubicacion concedido?}
    H -->|No| I[Permitir direccion manual y pin en mapa]
    H -->|Si| J[Proponer direccion; C confirma pin y detalles]
    I --> K[Validar direccion, cobertura y horario]
    J --> K
    K --> L{Hay servicio disponible?}
    L -->|No| M[Informar zona u horario; permitir corregir]
    M --> G
    L -->|Si| N[Mostrar comercios abiertos y catalogo]
    N --> O[C arma carrito de un comercio]
    O --> P{Sesion valida al comprar?}
    P -->|Si| Q([Validar checkout; F02])
    P -->|No| R[Crear cuenta o acceder por correo o telefono y codigo]
    R --> S{Verificacion correcta y cuenta habilitada?}
    S -->|Si| Q
    S -->|No| T[Reintento limitado o recuperacion de cuenta]
    T --> R
```

Negar ubicación o notificaciones no impide comprar: hay ingreso manual y seguimiento dentro de la app. La dirección incluye pin, calle, número, unidad y referencia; el cliente confirma cuál se usará. Al cambiar de comercio con carrito lleno se pide conservar el carrito anterior o reemplazarlo, sin borrar silenciosamente. **D01 aprobado:** explorar sin cuenta; comprar con cuenta usando correo o teléfono y código de verificación. No se exige disponer de ambos contactos. Asociar un segundo contacto a una cuenta existente requiere verificarlo y evitar duplicar la cuenta; nunca fusionar identidades por una coincidencia no verificada.

## F02 · Compra y entrega: flujo feliz

```mermaid
flowchart TD
    A([C inicia checkout]) --> B[Servidor revalida stock, precios, cobertura y horario]
    B --> C{Cambios respecto del carrito?}
    C -->|Si| D[Mostrar diferencias y solicitar nueva confirmacion]
    D --> B
    C -->|No| E[Mostrar comida, envio, servicio, descuentos y total; sin propina]
    E --> F[C confirma direccion, recepcion y pago]
    F --> G[Autorizar o cobrar una sola vez; F03 y D02]
    G --> H{Pago confirmado?}
    H -->|No o incierto| I([Resolver pago; F03])
    H -->|Si| J[Pedido pendiente de aceptacion; avisar a M]
    J --> K{M acepta dentro de 5 minutos?}
    K -->|No| L([Rechazo o expiracion; F04])
    K -->|Si| M[Confirmar pago final segun D02]
    M --> N{Pago listo para preparar?}
    N -->|No| I
    N -->|Si| O[M inicia preparacion; F busca R en paralelo]
    O --> P{Comida lista y R presente?}
    P -->|No| Q([Asignacion o demora; F05 y F06])
    P -->|Si| R[M y R verifican ID, bolsas y sellos]
    R --> S[Registrar entrega de custodia y retiro]
    S --> T[R en ruta; C ve seguimiento]
    T --> U[R llega; entrega presencial con PIN]
    U --> V{Recepcion validada?}
    V -->|No| W([Entrega fallida; F07])
    V -->|Si| X[Guardar entrega y comprobante]
    X --> Y[C recibe resumen, historial y acceso a ayuda]
    Y --> Z([Pedido entregado; liquidacion y eventual reclamo])
```

La búsqueda de R se coordina con el tiempo de preparación para evitar comida esperando. Una aceptación de M no basta para empezar si la captura requerida falló. No hay propinas, pedidos con efectivo ni entrega propia del comercio en esta V1. La pasarela está por definir: D02 debe resolver si se autoriza y luego captura o se cobra al inicio.

## F03 · Pago, respuesta incierta y duplicados

```mermaid
flowchart TD
    A([C confirma compra]) --> B[Crear intento unico vinculado a carrito y total]
    B --> C[Solicitar pago en linea]
    C --> D{Resultado confirmado por pasarela?}
    D -->|Rechazado| E[Informar rechazo; permitir otro medio sin duplicar]
    E --> B
    D -->|Pendiente o sin respuesta| F[Mostrar verificando pago; consultar mismo intento]
    F --> G{Se conoce resultado?}
    G -->|No| H[Conciliacion automatica y alerta a F; D13]
    H --> F
    G -->|Si| D
    D -->|Aprobado| I{Existe pedido de ese intento?}
    I -->|Si| J[Recuperar pedido existente y abrir seguimiento]
    I -->|No| K{Se puede crear pedido vigente?}
    K -->|Si| L[Crear una sola vez; pasar a F02]
    K -->|No| M[Anular autorizacion o reembolsar cobro; F11]
    J --> N([Sin segundo pedido ni segundo cobro])
    L --> N
    O([Reporte de cobro duplicado]) --> P[Comparar referencias; distinguir retencion y cobro]
    P --> Q{Duplicado real?}
    Q -->|Si| R[Devolver solo el exceso; costo F o proveedor; F11]
    Q -->|No| S[Explicar movimientos y mantener revision si hay disputa]
```

Volver atrás, doble clic, cerrar la app o recibir dos eventos no debe generar otra compra. Un pago tardío de un intento vencido no reactiva el pedido cancelado: se devuelve o anula. Si la pasarela no resuelve el estado, el caso permanece pendiente con atención al cliente; D13 fija cuándo escalar y qué comunicar. No informar pago fallido sin confirmar el resultado.

## F04 · Comercio: aceptación, stock y preparación

```mermaid
flowchart TD
    A([M recibe pedido]) --> B{Puede cumplirlo completo?}
    B -->|Si| C[M acepta y comunica tiempo de preparacion]
    B -->|No: cerrado, saturado o rechazo| D[Registrar causa y cancelar sin cargo a C; F11]
    B -->|No: falta producto antes de preparar| E[Cancelar pedido completo y devolver todo; sin sustituciones]
    E --> D
    A -->|M no responde en 5 minutos| J[Expirar aceptacion y liberar a R si existe]
    J --> D
    C --> K{Problema durante preparacion?}
    K -->|No| L[M marca listo y verifica contenido y sellos]
    L --> M([Retiro; F05])
    K -->|Demora| N[Actualizar ETA y alertar; F06]
    K -->|Imposible o riesgo alimentario| O[Detener pedido; F08 o F10]
```

**Aprobado:** M tiene 5 minutos para aceptar. Si falta un producto antes de preparar, cancelar todo y devolver lo cobrado; no quitar productos ni ofrecer sustituciones en ese caso. Si el faltante se descubre con preparación ya iniciada, F debe resolver el caso por incumplimiento, sin convertirlo en cancelación voluntaria de C ni aplicar unilateralmente una sustitución. **Causa propuesta:** M si mantiene abierto un local cerrado, acepta sin stock o no puede cumplir preparación. F si mostró disponibilidad incorrecta por una falla propia o envió el pedido a un local equivocado. Si la notificación no llegó, investigar conectividad e integración antes de imputar a M. Costos de comida efectivamente preparada y desplazamiento de R se resuelven en D06/D11; rechazar un pedido no genera por sí solo una multa aprobada.

## F05 · Asignación, local y retiro

```mermaid
flowchart TD
    A([F busca R; reloj desde aceptacion de M]) --> B[Ofertar a R disponible y habilitado]
    B --> C{R acepta antes de expirar?}
    C -->|No| D{Queda plazo inicial o extension autorizada?}
    D -->|Si| B
    D -->|No| E[F informa a C y M; evaluar detener cocina]
    E --> F{Queda extension unica disponible y C acepta con comida apta?}
    F -->|Si| A
    F -->|No, sin respuesta o maximo de 15 min| G([Cancelar sin costo a C; F08 y F11; F gestiona costo de M])
    C -->|Si| H[Confirmar asignacion unica y ETA de llegada]
    H --> I{R avanza y llega al local?}
    I -->|No: abandono o impedimento| J[Verificar seguridad y ubicacion; reasignar antes del retiro]
    J --> A
    I -->|Si| K{Pedido disponible y correcto?}
    K -->|No esta listo| L[Registrar espera; F06 y D11]
    K -->|Local cerrado o pedido inexistente| M[Verificar evidencia; F04 y F08]
    K -->|Ya fue retirado por otro| N[Abrir incidente de custodia; no reasignar a ciegas]
    N --> O[Investigar retiro; reponer o cancelar via F]
    K -->|ID, bolsas o sello incorrectos| P[No retirar; M corrige o F resuelve]
    P --> K
    K -->|Si| Q[Verificar ID de pedido, R, cantidad y sellos]
    Q --> R[Ambos registran traspaso; pedido retirado]
    R --> S([R en ruta; F06])
    L --> K
```

**Plazos aprobados:** búsqueda inicial de 10 minutos desde aceptación de M; una única extensión de hasta 5 minutos, solo si C acepta y la comida seguirá apta. Máximo absoluto de 15 minutos; una oferta, reasignación o espera de respuesta de C no reinicia ni pausa ese máximo. Sin aceptación o sin respuesta para extender, o al agotar el plazo, cancelar por falla de asignación y devolver todo lo cobrado; F gestiona el costo de M. Una reasignación posterior a haber contado con R debe respetar además el umbral de demora y la viabilidad; no se usa para reiniciar búsquedas indefinidas. R revisa identificación, bolsas y estado externo; no abre comida sellada para revisar ingredientes. El sello ayuda a investigar, pero no prueba por sí solo quién causó un faltante. M registra cuántas bolsas entrega y R cuántas recibe. Después del retiro no basta cambiar el nombre de R: una transferencia requiere autorización de F y un nuevo registro de custodia.

## F06 · Demoras, ruta y cambio de dirección

```mermaid
flowchart TD
    A([Alerta de atraso o cambio solicitado]) --> Z{Pedido activo con 30 min de atraso original?}
    Z -->|Si| Y[Cancelar automaticamente sin costo; F08 y F11]
    Z -->|No| B{Tipo de evento?}
    B -->|Preparacion| C[Consultar avance de M y recalcular ETA]
    B -->|R no avanza| D[Verificar GPS, contacto y seguridad]
    B -->|Trafico o clima| E[Evaluar ruta segura y viabilidad]
    C --> F{Entrega viable dentro de D05?}
    D --> F
    E --> F
    F -->|Si| V{Atraso de 15 min sobre hora original?}
    V -->|No| G[Informar ETA y opciones a C; monitorear]
    V -->|Si| W[Ofrecer a C cancelar sin costo o continuar]
    W --> X{C solicita cancelar?}
    X -->|Si| J
    X -->|No| G
    G --> H{Se recupera avance?}
    H -->|Si| I([Continuar retiro o entrega])
    H -->|No| F
    F -->|No| J[F ofrece cancelacion por falla sin penalizacion; F08]
    B -->|Cambio de direccion| K{Correccion de hasta 500 m adicionales y dentro de cobertura?}
    K -->|Si| L[Soporte valida factibilidad y ETA; sin recargo]
    L --> M{C acepta y R puede cumplir con seguridad?}
    M -->|Si| N[Guardar nueva direccion para este pedido y avisar a R]
    N --> I
    M -->|No| O[Conservar destino original o cancelar con revision; F08]
    K -->|No| O
    B -->|Riesgo o accidente| P([F10])
```

**D05 aprobado:** búsqueda 10 minutos más una extensión consentida de 5, máximo 15 desde aceptación de M. Independientemente, al cumplir 15 minutos de atraso sobre la hora de entrega originalmente confirmada, C puede cancelar sin costo si el pedido sigue activo; seguir esperando no reinicia ese derecho. Al alcanzar 30 minutos de atraso sobre esa misma hora original, el servidor cancela automáticamente sin costo si el pedido sigue activo, aunque C hubiera elegido continuar esperando. Esto no obliga a esperar dichos umbrales ante imposibilidad o riesgo. La hora original se conserva aunque cambie ETA. **D07 aprobado:** soporte autoriza solo correcciones menores dentro de cobertura, hasta 500 metros adicionales de recorrido, sin recargo; valida viabilidad y comunica dirección y ETA a R. Los 500 metros se miden como incremento del recorrido necesario, no como radio en línea recta. Cambios mayores se revisan como cancelación; no se cobra un recargo para eludir el límite aprobado. La app no promete tiempos nuevos sin sustento ni pide al repartidor conducir más rápido. La causa de un alimento frío se investiga entre preparación, espera en local, asignación y trayecto. Tráfico razonable o clima no prueban negligencia de R. Una corrección de error del mapa de F no debe cobrarse como error del cliente. El máximo aprobado de atraso es de 30 minutos sobre la hora original; no es 30 minutos desde que C optó por esperar. Antes de ejecutar el temporizador, el servidor revalida que la entrega no haya sido confirmada y resuelve una sola transición si coinciden cancelación y entrega. El cierre automático notifica a C, M y R y gestiona custodia y alimento mediante F07/F10, sin pedir a R que complete una entrega ya cancelada.

## F07 · Llegada, ausencia, PIN y entrega fallida

```mermaid
flowchart TD
    A([R llega al destino confirmado]) --> B{Destino y acceso seguros?}
    B -->|No| C[No exponerse; contactar a F; F10]
    B -->|Si| D[Registrar llegada valida y avisar a C]
    D --> E{C o receptor autorizado disponible?}
    E -->|Si| F[Verificar PIN de entrega presencial]
    F --> G{Validacion correcta?}
    G -->|Si| H[Entregar y confirmar una sola vez]
    H --> I([Entregado; acceso a reclamos F09])
    G -->|PIN o identidad no verificables| J[F aplica verificacion excepcional con evidencia]
    J --> K{F puede autorizar entrega legitima?}
    K -->|Si| H
    K -->|No| L[No marcar entregado; resolver entrega fallida]
    E -->|No| M[Esperar 5 minutos y realizar 2 intentos; registro visible para C]
    M --> N{C responde dentro del plazo?}
    N -->|Si| F
    N -->|No| O[F verifica direccion, intentos y fallas de comunicacion]
    O --> P{Ausencia atribuible a C demostrada?}
    P -->|Si| Q[Cobrar comida, envio y servicio; informar y permitir revision]
    P -->|No o incierto| R[F cubre provisionalmente; investigar]
    Q --> L
    R --> L
    L --> S[Soporte decide disposicion segura; retorno solo excepcional y coordinado]
    S --> T[Registrar no entregado o cancelado; devolver lo aprobado F11]
    T --> U([Cerrar operacion; incidente sigue si hay disputa])
```

El tiempo aprobado de espera es de **5 minutos, con 2 intentos de contacto y derivación a soporte** si C no responde. Se cuenta desde la llegada real validada al destino; no desde una pulsación remota. **Cargo aprobado:** comida, envío y servicio, únicamente después de que soporte confirme dirección correcta, espera e intentos acreditados y ausencia de fallas del servicio. Retener los conceptos ya cobrados no significa realizar un segundo cobro. GPS insuficiente requiere evidencia alternativa, sin asumir fraude. **Entrega aprobada:** presencial con PIN; si falla la validación, Operaciones verifica los antecedentes y Supervisión autoriza la verificación excepcional con evidencia. La V1 no ofrece entrega sin contacto. No se deja comida en la calle ni se entrega a un tercero no autorizado. La recepción por un tercero autorizado debe cumplir la verificación presencial; si no puede hacerlo, soporte resuelve la excepción. Un PIN no debe compartirse antes de tener el pedido a disposición. No se exige fotografiar personas ni interiores privados. Esta política debe mostrarse al comprador antes de confirmar la compra. **Alimento no entregado:** soporte registra disposición segura; retorno solo excepcional, seguro, útil y coordinado, con decisión manual de soporte sobre el pago excepcional en D11/F16. No se permite reentregar comida con integridad comprometida.

## F08 · Cancelación por etapa y causa

```mermaid
flowchart TD
    A([Solicitud o necesidad de cancelar]) --> B[Leer estado real y motivo; detener acciones incompatibles]
    B --> C{Causa es falla del servicio o seguridad?}
    C -->|Si| D[Sin penalizacion a C; anular o devolver total cobrado]
    D --> E[Separar costo final de M, F o causa en investigacion]
    C -->|No: decision voluntaria de C| F{M ya inicio preparacion comprobada?}
    F -->|No| G[Cancelar sin costo; liberar autorizacion o devolver todo]
    F -->|Si| H{Pedido retirado?}
    H -->|No| I[Cobrar solo comida preparada comprobada; devolver envio y servicio]
    H -->|Si| J[Cobrar comida y envio; devolver servicio]
    I --> K[Mostrar importe a retener y devolver antes de confirmar]
    J --> K
    K --> L{C confirma costo vigente?}
    L -->|No| M([Pedido continua con seguimiento])
    L -->|Si| N[Confirmar cancelacion de forma atomica]
    E --> N
    G --> N
    N --> O[Notificar a M y R; registrar custodia si fue retirado]
    O --> P[Gestionar alimento D10, pago de trabajo D11 y reembolso F11]
    P --> Q([Pedido cancelado; finanzas con estado propio])
```

**Aprobado en D06:** antes de iniciar preparación, incluso con aceptación de M, cancelar sin costo y devolver todo lo cobrado. Durante preparación y antes del retiro, cobrar solo comida preparada y comprobada, y devolver envío y servicio. Después del retiro, por cancelación voluntaria sin falla del servicio, cobrar comida y envío y devolver servicio. Debe conservarse evidencia de lo preparado o retirado y mostrarse el importe antes de confirmar. Retener conceptos ya cobrados no genera un segundo cobro. Aceptar no prueba haber preparado toda la comida. No hay propinas en V1. El cobro al cliente no fija por sí solo cuánto se paga a R: Supervisión decide cada pago excepcional, sin automatizar aprobación ni liquidación en V1; F16 registra la decisión y su ejecución. M no debe pedir al cliente que cancele para trasladarle una falla de stock. R puede dejar una asignación antes del retiro según procedimiento; eso no cancela automáticamente la compra. Si entrega y cancelación coinciden, se resuelve una sola transición con estado vigente y revisión de F; no se cancela una entrega ya confirmada mediante un evento tardío. La ausencia acreditada se resuelve por F07/D09, sin reclasificarla como cancelación voluntaria para cambiar el importe.

## F09 · Reclamos posteriores y atribución de responsabilidad

```mermaid
flowchart TD
    A([C reporta desde historial; ventana de 24 horas]) --> B[Crear o vincular incidente; registrar items y relato]
    B --> C{Riesgo alimentario o personal?}
    C -->|Si| D([Atencion prioritaria; F10])
    C -->|No| E[Revisar custodia, tiempos, pago y evidencia proporcionada]
    E --> F{Tipo de problema?}
    F -->|Faltante o producto incorrecto| G[Comparar pedido, bolsas, sello y entrega]
    F -->|Derrame, frio o mal estado| H[Distinguir embalaje, preparacion, espera y transporte]
    F -->|Nunca llego o receptor equivocado| I[Revisar destino, llegada, PIN y prueba de entrega]
    F -->|Cobro o importe| J([Revision financiera; F03 y F11])
    G --> K{Incumplimiento acreditado?}
    H --> K
    I --> K
    K -->|Si| L[Soporte determina alcance y justifica si el pedido es inutilizable]
    L --> M[Parcial: productos afectados; inutilizable: comida, envio y servicio]
    M --> N[F adelanta solucion aprobada; F11]
    N --> O{Causa suficientemente establecida?}
    O -->|M| P[Ajuste documentado al comercio; F12]
    O -->|R| Q[F cubre a C; revisar conducta y politica D11]
    O -->|F o incierta| R[F asume o mantiene investigacion de costo]
    K -->|Falta evidencia o hay contradiccion| S[Solicitar antecedentes proporcionales; revision humana D14]
    S --> T{Hay antecedentes suficientes para decidir?}
    T -->|Si| K
    T -->|No| U[Comunicar pendiente y fijar proximo seguimiento; D13]
    K -->|No, tras revision| V[Explicar rechazo y ofrecer apelacion]
    P --> W[Comunicar solucion y registrar cierre operativo]
    Q --> W
    R --> W
    V --> X([Apelacion disponible; F14])
    W --> X
```

**D14 aprobado:** ventana visible de 24 horas desde entrega registrada o cierre del pedido para faltantes, productos incorrectos y no recepción. Los reportes tardíos pasan a revisión humana, sin rechazo automático. Cliente y repartidor tienen 7 días corridos desde notificación válida de la resolución para apelar; revisa otro agente o administración, no la misma persona que resolvió originalmente. Excepciones tardías justificadas se revisan manualmente. Una notificación fallida no inicia el plazo de apelación. Riesgos alimentarios y cobros tienen atención separada. No se exige una foto imposible de un producto que nunca llegó. Fotos, historial o sello son indicios, no veredictos automáticos. La reiteración activa revisión; no basta para rechazar un reclamo legítimo. Un cliente nuevo no se presume fraudulento. **D15/D12 aprobados:** devolución al medio original de solo los productos afectados si el resto se puede consumir, conservando envío y servicio; si el pedido queda inutilizable, devolver comida, envío y servicio. Soporte evalúa y deja justificación, considerando pedido completamente equivocado, riesgo alimentario o falta de un componente esencial que impide consumir lo comprado. El riesgo alimentario activa F10 de inmediato, sin esperar la evaluación financiera. No se ofrece reposición ni hay propinas en esta V1. Un nuevo pedido voluntario de C conserva su propia compra y no reabre la orden entregada.

## F10 · Seguridad personal y alimentaria

```mermaid
flowchart TD
    A([Robo, accidente, agresion, alergeno o alimento sospechoso]) --> B{Hay peligro inmediato?}
    B -->|Si| C[Priorizar seguridad y asistencia local; detener operacion insegura]
    B -->|No| D[Atencion prioritaria de F]
    C --> D
    D --> E{Tipo de riesgo?}
    E -->|Personal o vial| F[Confirmar bienestar; no exigir continuar ni conseguir evidencia en peligro]
    E -->|Alimentario| G[Indicar no consumir; preservar datos de lote, producto y pedido si existen]
    G --> H[Avisar de inmediato a M y pausar producto o comercio afectado segun riesgo]
    F --> I[Informar a C; evaluar recuperacion segura o cancelar]
    H --> I
    I --> J[Resolver cobro o reembolso de C; F11]
    J --> K[Investigar causa y medidas; separar de sanciones y seguros]
    K --> L{Riesgo controlado y acciones pendientes asignadas?}
    L -->|No| M[Mantener prioridad y responsable de seguimiento]
    M --> K
    L -->|Si| N([Cerrar atencion inmediata; seguimiento especializado si corresponde])
```

La seguridad alimentaria rompe la regla de evitar contacto frecuente con M: aquí se contacta de inmediato. No se atribuye automáticamente el costo a R por sufrir robo o accidente. Cualquier responsabilidad, cobertura o sanción requiere revisar los hechos y el acuerdo aplicable; mientras tanto F resuelve al cliente. Una bolsa que perdió integridad o alimento posiblemente contaminado no se reasigna para entregarlo a otro comprador.

## F11 · Reembolso, resultado incierto y contracargo

```mermaid
flowchart TD
    A([Solucion monetaria aprobada]) --> B[Calcular saldo reembolsable por concepto y referencia]
    B --> C{Solo autorizacion sin captura?}
    C -->|Si| D[Solicitar anulacion o liberacion de retencion]
    C -->|No| E[Solicitar devolucion al medio original; D12]
    D --> F{Proveedor confirma resultado?}
    E --> F
    F -->|Pendiente o incierto| G[Mostrar en proceso; consultar misma referencia]
    G --> H{Supera plazo de confirmacion del proveedor?}
    H -->|No| F
    H -->|Si| I[Escalar a finanzas y proveedor; informar a C]
    I --> F
    F -->|Fallo confirmado| J[Investigar causa y reintentar sin duplicar]
    J --> F
    F -->|Exitoso| K[Registrar monto y referencia; notificar a C]
    K --> L[Separar reembolso emitido de abono bancario efectivo]
    L --> M([Conciliacion y cierre financiero])
    N([Aviso de contracargo]) --> O[Finanzas revisa entrega, cobro y devoluciones previas]
    O --> P[Coordinar con proveedor para evitar doble restitucion]
    P --> Q[Responder con evidencia y seguir plazos del proveedor]
    Q --> R{Disputa concluida?}
    R -->|No| S[Seguimiento financiero; no borrar historial]
    S --> Q
    R -->|Si| T[Registrar perdida o recuperacion y costo final]
```

Una orden cancelada puede tener devolución pendiente. Un reclamo resuelto puede seguir abierto financieramente. El total devuelto no supera lo efectivamente cobrado por esa compra, descontando devoluciones previas; una cortesía adicional tiene un registro separado. Descuentos se prorratean y no se devuelve el precio de lista que el cliente no pagó. Para combos debe existir un valor asignado a cada componente antes de reembolsar parcialmente. **D12 aprobado:** sin propinas; reclamo parcial devuelve productos afectados y conserva envío y servicio; pedido inutilizable devuelve comida, envío y servicio. D06 y D09 fijan sus propias reglas de cancelación y ausencia. La V1 incluye una sola promoción por pedido, sobre comida y con financiador F o M registrado; no se combinan. Las financiadas por M requieren su aprobación. Se restablece el cupón ante cancelación completa por falla del servicio o reembolso total por pedido entregado inutilizable. Si venció o terminó la campaña, soporte pide revisión administrativa sin prometer equivalente. En reembolso parcial no se reactiva y se devuelve solo lo efectivamente pagado por los productos afectados. Atención al cliente puede aprobar reembolsos claros que cumplen las reglas hasta el saldo cobrado reembolsable; administración autoriza cortesías adicionales, con registro separado. Cada compra debe conservar el financiador y la versión de la campaña para no atribuir el costo del descuento al participante equivocado. Los plazos del banco o pasarela no se prometen como inmediatos.

## F12 · Comercio: adelanto de FlashDrop y conciliación mensual

```mermaid
flowchart TD
    A([F resuelve al cliente y adelanta importe aprobado]) --> B{Hay evidencia para atribuir costo a M?}
    B -->|No| C[F absorbe provisionalmente; investigar sin descontar a M]
    B -->|Si| D[Crear ajuste por pedido, motivo, conceptos, monto y evidencia]
    D --> E[Notificar a M y habilitar consulta sin llamada rutinaria]
    E --> V{Notificacion valida confirmada?}
    V -->|No| W[Corregir canal; plazo de disputa aun no inicia]
    W --> E
    V -->|Si| F{M disputa dentro de 7 dias corridos?}
    F -->|Si| G[F revisa evidencia con responsable autorizado]
    G --> H{Corresponde cargo?}
    H -->|No| I[Revertir ajuste; F asume o reasigna causa]
    H -->|Parcial| J[Corregir monto y explicar resultado]
    H -->|Si| K[Confirmar ajuste e informar resultado]
    F -->|No al vencer los 7 dias| L[Ajuste firme; registrar vencimiento y notificacion valida]
    J --> K
    L --> K
    K --> M[Cierre mensual: sumar solo ajustes liquidables]
    M --> N[Emitir estado por pedido y compensar saldo segun acuerdo]
    N --> O{Saldo suficiente y pago conciliado?}
    O -->|Si| P([Conciliacion cerrada con comprobante])
    O -->|No| Q[Registrar cuenta por cobrar; administracion acuerda pago o arrastre]
    Q --> R[Seguimiento de finanzas y control de exposicion]
    C --> S([Revision de costo separada de la solucion a C])
    I --> S
```

**Firmeza aprobada:** si hubo notificación válida y M no disputa durante los 7 días corridos siguientes, el ajuste queda firme. Si la notificación falla, el plazo no inicia; conservar fecha y evidencia del aviso válido. Antes de vencer los 7 días el ajuste sigue pendiente; llegar al cierre mensual no lo vuelve firme antes de tiempo. Los ajustes disputados siguen en revisión y no se descuentan como firmes hasta resolver la disputa. **Saldo insuficiente aprobado:** registrar cuenta por cobrar y administración acuerda pago o arrastre; no se pausa al comercio automáticamente por ese único hecho. Un arrastre conserva la referencia original para evitar doble cobro. **Control de exposición aprobado:** administración revisa diariamente los adelantos y saldos por comercio; registra decisión y seguimiento. La V1 no pausa pedidos automáticamente por monto acumulado. La liquidación normal de ventas del comercio y el cierre mensual de incidencias son calendarios distintos: no se define aquí retener todas las ventas hasta fin de mes. Cada devolución debe distinguir importe devuelto a C, importe recuperable de M e importe absorbido por F. El cierre del mes no impide registrar una devolución tardía en el siguiente período.

## F13 · Alta, suspensión y continuidad operativa

```mermaid
flowchart TD
    A([M o R solicita alta]) --> B[Recibir identidad, contacto, documentos y cuenta de pago necesarios]
    B --> C[Verificar duplicados, vigencia y datos; revision autorizada]
    C --> D{Cumple requisitos?}
    D -->|No subsanable| E[Rechazar con motivo y canal de revision]
    D -->|Falta corregir| F[Solicitar correccion; mantener sin operar]
    F --> B
    D -->|Si| G[Activar rol, cobertura y condiciones aceptadas]
    G --> H[M publica menu y horarios; R configura disponibilidad]
    H --> I([Participante puede operar])
    J([Riesgo, documento vencido o incumplimiento]) --> K[F evalua suspension con motivo y evidencia]
    K --> L[Detener nuevas asignaciones o compras afectadas]
    L --> M{Tiene pedidos activos?}
    M -->|No| N[Notificar medida y procedimiento de revision]
    M -->|Si| O[F resuelve continuidad segura, reasignacion o cancelacion]
    O --> N
    N --> P{Causa corregida y reactivacion autorizada?}
    P -->|No| Q([Sigue suspendido; responsable de revision])
    P -->|Si| I
```

Los requisitos de alta, términos, cobertura y documentación deben concretarse para la operación local. Suspender no borra pedidos, evidencias ni pagos pendientes. El analista consulta agregados; soporte atiende casos; administración gestiona accesos y excepciones; finanzas concilia. La autorización de servidor debe impedir que cambiar un selector visual otorgue permisos reales.

## F14 · Soporte, errores técnicos y recuperación

```mermaid
flowchart TD
    A([Reporte o alerta automatica]) --> B[Vincular pedido y caso existente; asignar agente]
    B --> C{Prioridad?}
    C -->|Seguridad| D([F10])
    C -->|Pedido activo bloqueado| E[Atender por etapa; F03 a F08]
    C -->|Posterior o financiero| F[Atender F09 o F11]
    E --> G[Definir responsable, proxima accion y plazo D13]
    F --> G
    G --> H{Solucion dentro del permiso del agente?}
    H -->|No| I[Escalar sin abandonar responsable del caso]
    I --> J[Autorizado revisa y decide con evidencia]
    H -->|Si| K[Ejecutar accion una sola vez]
    J --> K
    K --> L{Confirmacion del servidor?}
    L -->|Resultado incierto| M[Consultar resultado antes de repetir]
    M --> L
    L -->|Fallo confirmado| N[Recuperar contexto y reintentar o derivar]
    N --> G
    L -->|Si| O[Verificar resultado operativo y avisar a afectados]
    O --> P{Quedan acciones o finanzas pendientes?}
    P -->|Si| Q[Mantener seguimiento con responsable y fecha]
    Q --> G
    P -->|No| R[Resolver y cerrar conservando historial]
    R --> S{Nueva evidencia o apelacion?}
    S -->|Si| T[Reabrir incidente; no reabrir pedido terminal]
    T --> G
    S -->|No| U([Caso cerrado])
```

**Caída general:** bloquear nuevas compras si no se puede garantizar operación; recuperar pedidos existentes desde el servidor; priorizar pedidos retirados; usar el canal alternativo acordado; no declarar entregado o reembolsado por el solo hecho de haber pulsado un botón. Sin conexión, la acción de entrega queda pendiente hasta validación. Si las notificaciones fallan, el estado sigue visible dentro de la app. **D13 aprobado:** soporte en vivo durante toda la operación y hasta resolver el último pedido activo; asuntos financieros no urgentes con seguimiento en horario administrativo. Los casos pendientes se traspasan con responsable al terminar un turno. **Permisos aprobados:** soporte aprueba reembolsos conforme a política hasta el saldo efectivamente cobrado del pedido; administración aprueba cortesías adicionales. El límite es acumulado por pedido, descontando devoluciones previas, no un límite nuevo por cada solicitud. **Objetivos de primera atención aprobados para el piloto:** seguridad inmediata; pedidos activos bloqueados hasta 2 minutos; reclamos posteriores hasta 24 horas. El reloj comienza al recibir el reporte o alerta, no al abrirlo un agente. Un acuse automático no cuenta como primera atención humana. Superar el objetivo genera alerta y escalamiento a administración, sin liberar al responsable original hasta que otro acepte el caso. No son promesas de resolución ni plazos de devolución bancaria. **Investigación pendiente aprobada:** conservar responsable y fecha de seguimiento comunicada al afectado. Si faltan antecedentes, no dar por probado el incumplimiento ni ejecutar por esa sola causa un reembolso; cualquier cortesía anticipada requiere aprobación de administración, se registra aparte y no cierra la investigación.

## F15 · Estados separados para desarrollo

```mermaid
flowchart LR
    subgraph O[Pedido operativo]
        O1[Pendiente de aceptacion] --> O2[Aceptado]
        O2 --> O3[En preparacion]
        O3 --> O4[Listo para retiro]
        O4 --> O5[Retirado y en ruta]
        O5 --> O6[En destino]
        O6 --> O7[Entregado]
        O1 --> O8[Cancelado]
        O2 --> O8
        O3 --> O8
        O4 --> O8
        O5 --> O8
        O6 --> O9[No entregado]
        O6 --> O8
    end
    subgraph I[Incidente independiente]
        I1[Abierto] --> I2[En atencion]
        I2 --> I3[Pendiente de tercero con fecha]
        I3 --> I2
        I2 --> I4[Resuelto]
        I4 --> I5[Cerrado]
        I4 --> I2
        I5 --> I2
    end
    subgraph P[Pago independiente segun D02]
        P1[Pendiente] --> P2[Autorizado si aplica]
        P2 --> P3[Capturado]
        P1 --> P3
        P2 --> P4[Autorizacion anulada]
        P1 --> P5[Rechazado]
        P3 --> P6[Reembolso pendiente]
        P6 --> P7[Reembolso parcial o total confirmado]
        P6 --> P8[Reembolso fallido o incierto]
        P8 --> P6
    end
```

La asignación de R tiene estado propio: sin asignar, buscando, oferta pendiente, asignado y finalizado/liberado. Corre en paralelo con preparación y no sustituye al estado operativo. Reembolso es un registro con monto, concepto y referencia; pueden existir varios parciales hasta el saldo cobrado. Contracargo tiene expediente propio. Los estados terminales de pedido no retroceden por resolver o reabrir un incidente. Este diagrama resume transiciones: cada comando necesita validar actor, etapa, versión y política aplicable.

## F16 · Pagos excepcionales al repartidor: decisión manual

```mermaid
flowchart TD
    A([Espera, viaje frustrado, cancelacion o retorno autorizado]) --> B[Registrar solicitud vinculada a pedido y R]
    B --> C[Soporte revisa recorrido, tiempos y antecedentes]
    C --> D{Decision manual de soporte?}
    D -->|Faltan antecedentes| E[Dejar pendiente con responsable y proxima accion]
    E --> C
    D -->|No corresponde| F[Registrar motivo y comunicar decision a R]
    D -->|Corresponde| G[Registrar importe aprobado, conceptos y justificacion]
    G --> H[Registrar obligacion y gestionar pago manual]
    H --> I{Pago realmente confirmado?}
    I -->|Pendiente o incierto| J[Consultar referencia; no repetir pago a ciegas]
    J --> I
    I -->|Fallo confirmado| N[Corregir causa y gestionar reintento unico]
    N --> H
    I -->|Si| K[Guardar comprobante, fecha y referencia]
    K --> L([Pago excepcional cerrado])
    F --> M([Solicitud decidida; revision si R aporta nuevos antecedentes])
```

La solicitud no genera un pago automático. Registrar aprobación tampoco significa que el dinero ya fue transferido. Soporte decide caso a caso según lo aprobado para V1; la persona autorizada ejecuta el pago manual con trazabilidad y sin duplicarlo. Rechazo, aprobación, pago pendiente y pago confirmado son estados distintos. El cierre operativo del pedido no borra esta obligación ni obliga a marcarla pagada. Este procedimiento no fija la tarifa ordinaria del repartidor ni autoriza multas o descuentos por reclamos. La resolución al comprador continúa independientemente de esta decisión.

## F17 · Promociones, financiador y recuperación del cupón

```mermaid
flowchart TD
    A([C selecciona promocion antes de pagar]) --> B[Validar vigencia, elegibilidad, minimo y usos disponibles]
    B --> C{Promocion valida y financiador registrado?}
    C -->|No| D[Explicar motivo; permitir elegir otra o comprar sin promocion]
    D --> Q{C elige otra promocion?}
    Q -->|Si| A
    Q -->|No| R([Continuar checkout sin promocion; F02])
    C -->|Si| E[Aplicar una sola promocion sobre comida; no combinar F y M]
    E --> F[Mostrar descuento, financiador, envio, servicio y total]
    F --> G[C confirma; registrar campana y descuento por producto]
    G --> H[Reservar y consumir uso sin duplicar; seguir F02 y F03]
    H --> I{Resultado posterior?}
    I -->|Entrega conforme| J[Liquidar descuento al financiador registrado]
    I -->|Cancelacion completa por falla del servicio| K[Devolver importe correspondiente; evaluar recuperacion de cupon]
    I -->|Entregado inutilizable con reembolso total| K
    I -->|Cancelacion voluntaria o ausencia atribuible a C| L[Aplicar D06 o D09; no restablecer cupon]
    I -->|Reembolso parcial| M[Devolver solo importe pagado por productos afectados]
    M --> N[No reactivar cupon ni recobrar descuento de otros productos]
    K --> X{Cupon y campana siguen vigentes?}
    X -->|Si| O[Restablecer uso una sola vez y ajustar financiacion]
    X -->|No| Y[Soporte solicita revision administrativa; sin prometer equivalente]
    Y --> Z{Administracion resolvio?}
    Z -->|No| S[Mantener asunto de cupon pendiente con seguimiento]
    S --> Z
    Z -->|Si| T[Registrar y comunicar decision; beneficio solo si fue autorizado]
    T --> P
    J --> P([Conciliacion de campana y pedido])
    L --> P
    N --> P
    O --> P
```

Una campaña registra financiador F o M, importe o porcentaje, tope, vigencia y elegibilidad; las campañas financiadas por M requieren su aprobación. No puede aplicarse a envío ni servicio ni apilarse con otra promoción. Esos parámetros son configuración de campañas, no valores fijos deducidos por desarrollo. Antes de cobrar se confirma el total; si cambia la elegibilidad, C vuelve a consentir.

El pedido conserva el descuento asignado a cada producto: un reembolso parcial devuelve su importe neto efectivamente pagado y no quita retroactivamente la promoción del resto del pedido. La devolución monetaria, el uso del cupón y el subsidio del financiador tienen registros independientes para evitar devolución o recuperación duplicadas. El mismo cupón no puede consumirse dos veces por reintento de pago. Si la compra nunca se concreta, se libera una reserva de uso; eso es distinto de restablecer un cupón consumido por una cancelación.

**Excepciones aprobadas en D12:** un pedido entregado completamente inutilizable, con devolución de comida, envío y servicio, también permite recuperar el cupón como falla total del servicio; el pedido sigue entregado y no se cambia su estado a cancelado. Si el cupón venció o la campaña terminó, soporte solicita revisión a administración sin prometer un cupón equivalente ni reactivar automáticamente una campaña finalizada. La decisión administrativa se registra y comunica; un beneficio nuevo solo existe si fue autorizado. Este seguimiento no retrasa la devolución de dinero aprobada. Los cupones de cortesía no sustituyen dicha devolución.

## F18 · Apelación de cliente o repartidor

```mermaid
flowchart TD
    A([C o R discrepa de una resolucion]) --> B[Registrar apelacion vinculada al caso original]
    B --> C{Dentro de 7 dias desde notificacion valida?}
    C -->|Si o sin notificacion valida| D[Asignar otro agente o administracion]
    C -->|No| E[Revision humana de excepcion tardia justificada]
    E --> F{Se admite excepcion?}
    F -->|Si| D
    F -->|No| G[Comunicar motivo y conservar antecedentes]
    D --> H[Revisar decision, evidencia y nuevos antecedentes]
    H --> I{Hay base suficiente para decidir?}
    I -->|No| J[Pendiente con responsable y fecha de seguimiento]
    J --> H
    I -->|Si| K[Confirmar o corregir resolucion con justificacion]
    K --> L[Ejecutar ajustes autorizados sin duplicar pagos o devoluciones]
    L --> M[Notificar resultado y registrar revision independiente]
    M --> N([Apelacion resuelta; finanzas siguen si estan pendientes])
    G --> N
```

El plazo de apelación de C/R es distinto de las 24 horas para reportar un problema operativo y de los 7 días de disputa del comercio. Resolver una apelación no modifica por sí solo un pedido entregado o cancelado ni autoriza descuentos al repartidor. La revisión debe conservar la decisión original y su corrección; no sobrescribir evidencia ni inventar una segunda compra.

## 3. Matriz propuesta de causas y costos

En todas las filas F coordina la atención. **“R causante” no significa “descuento autorizado a R”.** La imputación final requiere evidencia y la política aprobada.

| Caso | Causa a investigar | Solución propuesta a C | Costo final propuesto |
|---|---|---|---|
| Local cerrado marcado abierto o rechazo por falta de stock | M, salvo falla de disponibilidad de F | Anulación o devolución total | M por conceptos atribuibles y acordados; falla técnica propia a F |
| Comercio no recibe pedido por integración caída | F o proveedor; verificar | Cancelación sin penalización y devolución | F frente a C; posible recuperación del proveedor |
| Producto faltante en bolsa íntegra | Preparación de M; revisar bolsas y custodia | Devolver afectado; D15 | M solo con atribución sustentada |
| Pedido completo equivocado | Despacho M o intercambio R | Devolución completa si inutilizable; D15 | M o F según causa; revisión R sin débito automático |
| Envase inadecuado, derrame previo al retiro | M | Devolver afectado | M |
| Golpe o mala manipulación durante reparto | R, si se acredita | F adelanta devolución | F frente a C; administración revisa manualmente conducta de R, sin descuentos automáticos |
| Frío o demora por cocina | M según marcas de tiempo | D05/D15 según impacto real | M por parte atribuible y acordada |
| Frío o demora por falta de flota | F | Cancelación sin penalización o devolución según impacto | F |
| Accidente, robo o clima extraordinario | No presumir culpa | Proteger seguridad; devolución si no se cumple | F provisionalmente; cobertura y causa por revisar |
| R abandona antes del retiro | Verificar impedimento o abandono | Reasignar dentro de plazo; si no, cancelar | F frente a C; D11 respecto de R |
| R desaparece después del retiro | Verificar seguridad y custodia | Investigar y resolver entrega o devolución | F adelanta; conducta R se revisa aparte |
| C no aparece con llegada e intentos acreditados | C si soporte confirma dirección correcta y ausencia de falla del servicio | Tras 5 min y 2 intentos, soporte verifica; cobrar comida, envío y servicio; derecho a revisión | C por esos conceptos; Supervisión decide el pago excepcional a R en F16 |
| C anotó otra dirección | C, salvo geocodificación de F | D07: corregir si viable o revisar cancelación | D06/D07, sin cargo nuevo unilateral |
| PIN incorrecto u olvidado | No prueba culpa | Verificación excepcional; sin entrega ficticia | F provisionalmente si no hay causa acreditada |
| Marcado entregado, C niega recepción | Custodia y prueba en disputa | Investigación y medida D13 | Sin atribución automática; F adelanta si aprueba solución |
| Cobro duplicado o pago sin pedido | F/pasarela | Devolver exceso o total sin pedido | F frente a C; recuperación de proveedor si procede |
| Error de precio detectado antes de confirmar | Oferta M o F | Reconfirmar o permitir desistir | Sin cobro no consentido |
| Alergeno o instrucción esencial aceptada e incumplida | M; revisar transmisión por F | Prioridad de seguridad y devolución correspondiente | M o F según causa; otros daños por vía especializada |
| Arrepentimiento sin falla del servicio | C | Antes de preparar: sin costo y devolución total. Durante preparación: solo comida preparada comprobada. Tras retiro: comida y envío; devolver servicio | C según etapa aprobada D06; Supervisión decide el pago excepcional a R en F16 |
| Reclamo sin prueba suficiente | Indeterminada | Revisión humana; no rechazo automático | F provisional si decide compensar; no cargar a M sin sustento |
| Reclamo abusivo confirmado tras revisión | C o colusión probada | Explicar decisión y ofrecer apelación | No devolución indebida; medidas de cuenta documentadas |
| Falla de cupones, tarifa o cálculo del total | F o campaña M según acuerdo | Corregir cobro real | Responsable acreditado; no trasladar error no consentido a C |

## 4. Casos adicionales que los flujos deben cubrir

Todos heredan el diagrama indicado y deben terminar con resultado o pendiente trazable.

| ID | Altercado o falla | Tratamiento esperado | Flujo |
|---|---|---|---|
| A01 | Versión incompatible, app no carga o servidor caído | Error recuperable; pedido activo preservado | F01/F14 |
| A02 | Contacto ya registrado, código vencido, cuenta bloqueada | Recuperar acceso y revisar identidad sin duplicar cuenta | F01 |
| A03 | Permiso de ubicación o notificaciones negado | Dirección manual y seguimiento dentro de app | F01 |
| A04 | Dirección incompleta, pin inconsistente o zona sin cobertura | Corregir antes de cobrar; advertencia clara | F01/F02 |
| A05 | Comercio cierra o cambia menú mientras C paga | Revalidar oferta y consentimiento; no modificar precio en silencio | F02/F04 |
| A06 | Carrito cambia y deja de cumplir mínimo o promoción antes de confirmar | Revalidar una sola promoción y mostrar nuevo total antes de pagar; faltante antes de preparar cancela todo por D04 | F02/F04/F17 |
| A07 | Pago rechazado, autenticación bancaria abandonada | Reintento con estado previo conocido | F03 |
| A08 | Aprobación tardía tras abandonar o cancelar | No reactivar pedido; anular o devolver | F03/F11 |
| A09 | Doble clic, reconexión o callback duplicado | Una compra y un cargo por intento | F03/F14 |
| A10 | Dos R aceptan la misma oferta | Solo una asignación confirmada por servidor | F05 |
| A11 | Comercio acepta después del vencimiento | Rechazar aceptación tardía y avisar; no iniciar cocina | F04 |
| A12 | Nadie responde por el comercio | Expirar tras 5 minutos, cancelar y liberar o devolver fondos | F04 |
| A13 | R no llega, cancela repetidamente o reporta vehículo averiado | Verificar seguridad, reasignar antes del retiro | F05/F10 |
| A14 | Pedido listo pero sin flota, comida pierde calidad | Máximo de espera y solución sin penalización a C | F05/F06 |
| A15 | R dice haber llegado, GPS no coincide | Revisar ubicación y evidencia alternativa | F05/F07 |
| A16 | Dos bolsas; se retira solo una | Registro de cantidad permite ubicar quiebre de custodia | F05/F09 |
| A17 | Pedido retirado por desconocido o cuenta suplantada | Bloquear nuevo retiro y abrir investigación prioritaria | F05/F14 |
| A18 | No hay internet al retirar o entregar | Estado pendiente; sincronizar y validar sin duplicar | F05/F07/F14 |
| A19 | Cambiar R después del retiro | Transferencia autorizada con custodia; no simple cambio de nombre | F05/F10 |
| A20 | R pide dinero extra o pago directo | No corresponde al modelo solo en línea; F investiga y resuelve | F09/F14 |
| A21 | Cliente solicita parada extra o cambio fuera de cobertura | No ampliar unilateralmente; aplicar D07 | F06 |
| A22 | Acceso a edificio bloqueado o receptor es un tercero | Contacto y autorización; no forzar ingreso | F07 |
| A23 | C no tiene PIN o PIN fue usado sin recibir | Verificación y disputa; no asumir recepción | F07/F09 |
| A24 | R inicia temporizador lejos del destino | Invalidar espera no acreditada; revisión humana | F07 |
| A25 | C rechaza recepción por bolsa rota o comida visible dañada | Registrar rechazo con causa de servicio; no clasificar como ausencia | F07/F09 |
| A26 | R entrega a vecino o conserje no autorizado | Incumplimiento a investigar; resolver a C | F07/F09 |
| A27 | Foto de entrega en lugar distinto o sin pedido visible | Evidencia insuficiente; revisión de destino y custodia | F09 |
| A28 | Falta bebida, ingrediente o parte de combo | Valorar componente con regla previa; D15 | F09/F11 |
| A29 | Producto correcto pero preferencia subjetiva no satisfecha | Distinguir defecto verificable y cortesía; revisión de F | F09 |
| A30 | Sustitución no autorizada o alérgeno ignorado | No tratar como pedido cumplido; seguridad si procede | F04/F09/F10 |
| A31 | Fotos no cargan o persona no puede aportarlas | Conservar reporte y ofrecer otra evidencia; no cerrar automáticamente | F09/F14 |
| A32 | Reporte duplicado por chat y app | Un caso vinculado; no dos devoluciones | F09/F11 |
| A33 | Pedido entregado y cancelación simultánea | Resolver estado vigente una vez; F revisa conflicto | F08/F14 |
| A34 | Reembolso parcial previo y nuevo reclamo legítimo | Descontar solo lo ya devuelto; mantener saldo correcto | F11 |
| A35 | Tarjeta vencida o medio original no recibe devolución | Pasarela confirma vía alternativa; no enviar a cuenta no verificada | F11 |
| A36 | Banco muestra retención y cobro como dos movimientos | Confirmar referencias antes de declarar duplicado | F03/F11 |
| A37 | Contracargo después de devolución | Conciliar con proveedor y evitar doble restitución | F11 |
| A38 | Comercio disputa o deja de operar antes de cierre mensual | Evidencia accesible, ajuste en revisión y cuenta por cobrar D16 | F12 |
| A39 | Saldo del comercio no cubre devoluciones | Registrar cuenta por cobrar; administración acuerda pago o arrastre; no retrasar devolución a C ni duplicar cargo | F12 |
| A40 | Comercio reincide en faltantes o riesgos | Aviso operativo y plan correctivo; posible pausa documentada | F12/F13 |
| A41 | R, M o C suspendido con pedido en curso | Resolver continuidad y pagos; no abandonar orden | F13/F14 |
| A42 | Cuenta comprometida o cambio de datos bancarios sospechoso | Revocar sesiones, verificar titular y derivar pagos afectados | F13/F14 |
| A43 | Dos agentes resuelven o reembolsan al mismo tiempo | Control de versión y saldo; una ejecución válida | F11/F14 |
| A44 | Termina turno de soporte con pedido o incidente pendiente | Traspaso con responsable y próxima acción | F14 |
| A45 | Envío de notificación falla | Estado visible y canal alternativo; no declarar aviso recibido | F14 |
| A46 | Reaparece evidencia después del cierre | Reabrir caso, conservar historial y revisar ajuste | F09/F12/F14 |
| A47 | R vuelve con alimento y M lo rechaza | F define disposición D10; no cobrar a C por un retorno no acordado | F07/F10 |
| A48 | Solicitud de borrar cuenta con reclamo o dinero pendiente | Registrar petición y canal de privacidad; conservar lo necesario según política aplicable | F14 |

## 5. Registro consolidado de decisiones

Las decisiones confirmadas se reflejan en los diagramas y en este registro. D02 es la dependencia técnico-funcional pendiente: el usuario confirmó que la pasarela está por definir. Los criterios generales de atribución de la matriz son recomendaciones de diseño basadas en los hechos; no implican atribuir culpa sin investigación.

| ID | Estado | Regla consolidada |
|---|---|---|
| D01 | Acceso aprobado | Explorar sin cuenta; comprar con cuenta usando correo o teléfono y código de verificación |
| D02 | Pasarela por definir, confirmado por el usuario; ciclo de cobro pendiente | Al elegir proveedor, verificar autorización/captura. Propuesto: autorizar al comprar y capturar al aceptar antes de preparar; alternativa cobro inicial y devolución ante rechazo |
| D03 | Plazo de aceptación aprobado | M dispone de 5 minutos; después expira y se libera o devuelve el pago. No aplica plazo de modificación por stock antes de preparar, porque D04 cancela todo |
| D04 | Falta de stock antes de preparar aprobada | Cancelar pedido completo y devolver todo lo cobrado; sin quitar productos ni sustituir |
| D05 | Búsqueda y límites de atraso aprobados | Búsqueda inicial 10 min desde aceptación M y una extensión de 5 con consentimiento y comida apta; máximo 15. Sin consentimiento/respuesta o plazo agotado: cancelar y devolver todo, F gestiona costo M. Desde 15 min de atraso original C puede cancelar sin costo; a los 30 min cancelar automáticamente si sigue activo, aunque C eligiera esperar |
| D06 | Cargos por etapa aprobados | Antes de preparar, aunque M haya aceptado: sin costo y devolución total. Durante preparación antes del retiro: solo comida preparada comprobada; devolver envío y servicio. Después del retiro: comida y envío; devolver servicio. Mostrar importe antes de confirmar |
| D07 | Correcciones menores, límite y costo aprobados | Hasta 500 m adicionales de recorrido, sin recargo, dentro de cobertura y con autorización de soporte; comunicar dirección y ETA a R. Cambios mayores se revisan como cancelación |
| D08 | Modalidad de entrega aprobada | Presencial con PIN; Operaciones verifica los antecedentes y Supervisión autoriza la excepción. Sin entrega sin contacto en V1 |
| D09 | Procedimiento y cargo aprobados | 5 min desde llegada válida, 2 intentos y derivación a soporte. Si soporte confirma dirección correcta, espera e intentos y ausencia de fallas del servicio: cobrar comida, envío y servicio. Ante GPS o comunicación fallidos: revisar, sin atribuir ausencia automáticamente |
| D10 | Disposición aprobada; retorno con pago excepcional manual D11/F16 | Soporte decide disposición segura; retorno al comercio solo excepcional, seguro, útil y coordinado. No reentregar alimento comprometido |
| D11 | Pagos excepcionales y revisión de conducta aprobados | Operaciones prepara el caso, Supervisión decide manualmente con importe y motivo, y Finanzas ejecuta y registra el comprobante en F16; sin automatización en V1. Administración revisa evidencia, escucha a R y decide advertencia, capacitación o suspensión; sin descuentos automáticos. Tarifa ordinaria de reparto se define aparte |
| D12 | Sin propinas, tarifas de reclamos y promociones aprobadas | Reclamo parcial: productos afectados; inutilizable: comida, envío y servicio. Cancelación D06 y ausencia D09 conservan reglas. Una promoción por pedido, solo comida, financiador F o M registrado; campaña financiada por M requiere su aprobación. Cupón se restablece ante cancelación completa por falla del servicio o reembolso total de entregado inutilizable. Si venció/campaña terminó, administración revisa sin prometer equivalente. Parcial: no reactivar; devolver neto pagado. Cortesías adicionales: D13 |
| D13 | Cobertura, permisos, primera atención e investigación pendiente aprobados | En vivo hasta resolver último activo; finanzas no urgentes en horario administrativo. Atención al cliente aprueba casos claros hasta el saldo reembolsable conforme a reglas. Supervisión revisa disputados; administración autoriza cortesías. Piloto: seguridad inmediata, activos bloqueados hasta 2 min, posteriores hasta 24 h; alerta y escalamiento si se excede. Investigación sin evidencia: pendiente con responsable y fecha; cortesía anticipada solo administración, sin cerrar caso. No confundir primera atención con resolución |
| D14 | Ventanas de reporte y apelación aprobadas | Reporte operativo: 24 h desde entrega registrada o cierre, con revisión tardía. Apelación de cliente/R: 7 días corridos desde notificación válida; revisión por otra persona, con excepciones tardías justificadas. Riesgos alimentarios y cobros por vía separada |
| D15 | Compensación y criterio de inutilización aprobados | Reembolso de productos afectados al medio original; pedido inutilizable devuelve comida, envío y servicio; sin reposición. Soporte evalúa y justifica considerando pedido completamente equivocado, riesgo alimentario o falta de componente esencial que impide consumir lo comprado |
| D16 | Esquema de ajuste, deuda y exposición aprobado | F adelanta, avisa y da 7 días corridos desde notificación válida para disputar. Sin disputa al vencer: firme. Disputados en revisión. Cierre mensual de firmes. Saldo insuficiente: cuenta por cobrar y acuerdo administrativo de pago o arrastre. Administración revisa exposición diariamente; sin pausa automática por monto |

**Estado al consolidar:** decisiones de negocio consultadas incorporadas, incluidas las excepciones de cupones y los anticipos durante investigación. D02 queda explícitamente por definir; elegir una pasarela requiere verificar capacidades y concretar el ciclo de cobro antes de cerrar la integración de pagos.

## 6. Contrato funcional mínimo para empezar desarrollo

Se puede iniciar el desarrollo de estados, autenticación, catálogo, seguimiento, incidentes, permisos y trazabilidad conforme a las decisiones confirmadas. La integración de pagos conserva D02 pendiente hasta elegir proveedor y validar su ciclo de autorización/captura. Los parámetros operativos y comerciales del lanzamiento se configuran expresamente; el desarrollador no inventa importes ni declara capacidades de una pasarela sin verificar.

Cada pedido conserva: versión de políticas aceptadas, precios y descuentos confirmados, destino y cambios autorizados, referencias de pago, tiempos de cada etapa, asignaciones de R, transferencias de custodia, prueba de entrega y vínculo a casos. Cada caso conserva: causa reportada, atribución provisional/final, evidencia, agente, siguiente acción, vencimiento, solución al cliente, monto adelantado por F, monto recuperable por participante y estado de disputa.

| Criterio de aceptación | Resultado verificable |
|---|---|
| Compra repetida por red o doble clic | Un pedido y un cobro por intento |
| Pago aprobado sin pedido viable | Anulación o devolución trazable, sin orden fantasma |
| M acepta tarde o falla captura | No inicia preparación de una orden no habilitada |
| M no acepta dentro de 5 minutos | Pedido expira; liberar o devolver pago; rechazar aceptación tardía |
| Falta producto antes de preparar | Cancelar pedido completo y devolver todo; sin sustitución ni eliminación parcial |
| Sin flota o atraso agotado | Salida explícita con aviso, cancelación y tratamiento financiero |
| Búsqueda de R agotada | 10 min iniciales y una extensión consentida de 5; máximo 15 desde aceptación de M; no reiniciar por candidato; devolución total si no se asigna |
| Atraso sobre hora de entrega original | Desde 15 min C puede cancelar sin costo; a los 30 cancelar automáticamente si sigue activo. ETA nueva no reinicia plazos; entrega confirmada no se cancela |
| Reclamo operativo | Ventana de 24 h desde entrega registrada o cierre; reportes tardíos a revisión humana |
| Retiro de dos bolsas | Cantidad y custodia registradas por ambos participantes |
| Cliente ausente | 5 minutos desde llegada válida y 2 intentos acreditados; soporte confirma dirección correcta y ausencia de fallas del servicio antes de cobrar comida, envío y servicio |
| Cancelación voluntaria durante preparación, antes del retiro | Cobrar solo comida preparada comprobada; devolver envío y servicio; importe visible antes de confirmar |
| Cancelación voluntaria antes de iniciar preparación | Sin costo y devolución total, incluso si M ya aceptó |
| Cancelación voluntaria después del retiro, sin falla del servicio | Cobrar comida y envío; devolver servicio; importe visible antes de confirmar |
| Faltante o producto incorrecto confirmado | Parcial: productos afectados, conservar envío y servicio. Inutilizable justificado por soporte: comida, envío y servicio. Medio original, sin reposición |
| Prueba de entrega | Presencial con PIN; excepción autorizada por soporte, sin confirmación libre de R |
| Comida no entregada | Soporte registra disposición segura; retorno excepcional coordinado; pago excepcional decidido manualmente por Supervisión, F16 |
| Propinas | No mostrar, cobrar ni liquidar propinas en V1 |
| Corrección de dirección | Hasta 500 m adicionales, sin recargo; cobertura, viabilidad y autorización de soporte |
| Pago excepcional a R | Decisión manual por soporte, con monto y motivo; pago confirmado solo con comprobante, sin automatización V1 |
| Cobertura de soporte | En vivo hasta resolver el último pedido activo; finanzas no urgentes en horario administrativo |
| Primera atención en piloto | Seguridad inmediata; activo bloqueado hasta 2 min; posterior hasta 24 h; alertar y escalar al exceder; no contar acuse automático como atención humana |
| Revisión de R causante | Administración revisa y escucha al repartidor; medida manual documentada, sin descuentos automáticos |
| Exposición del comercio | Revisión administrativa diaria; sin pausa automática por monto; cuenta por cobrar y acuerdos conservan trazabilidad |
| Ajuste al comercio | Notificación al ocurrir, 7 días corridos para disputar, revisión de disputados y conciliación mensual de firmes |
| Firmeza del ajuste | Solo tras notificación válida y 7 días sin disputa; una notificación fallida no inicia el plazo |
| Recuperación de cupón | Cancelación completa por falla del servicio o reembolso total de entregado inutilizable; una restitución por uso. Si venció/campaña terminó, revisión administrativa sin prometer equivalente. Sin reactivación por parcial |
| Reembolso parcial con promoción | Devolver neto efectivamente pagado por lo afectado, sin recobrar descuento del resto |
| Promociones | Una por pedido, solo comida; financiador F o M y aprobación de M si la financia; conservar campaña y desglose |
| Incidente resuelto en orden cancelada | El pedido permanece cancelado |
| Reembolso repetido o concurrente | No supera saldo cobrado ni duplica referencia |
| Permiso de reembolso | Soporte aprueba conforme a política hasta saldo reembolsable; cortesías adicionales solo con aprobación de administración |
| Apelación de cliente o R | 7 días corridos desde notificación válida, revisión por otra persona; excepciones tardías justificadas |
| Comercio disputa un cargo | Evidencia y estado visibles; devolución aprobada de C sigue su curso |
| Evento tardío, desconexión o conflicto | Servidor valida estado vigente; no inventa éxito local |
| Cierre mensual con disputa o saldo insuficiente | Solo ajustes firmes; disputados en revisión; insuficiencia crea cuenta por cobrar y acuerdo administrativo sin doble cargo |
| Operador sin permiso o cuenta revocada | Servidor deniega acción, independientemente de la pantalla |
| Investigación sin evidencia suficiente | Caso pendiente con responsable y fecha; cortesía anticipada solo administración, sin cerrar investigación |

### Configuración e integración que debe concretarse para el lanzamiento

Estos puntos son parámetros o dependencias del producto; no cambian por sí solos las decisiones confirmadas de los flujos.

| Pendiente | Responsable de definición | Efecto |
|---|---|---|
| Elegir pasarela y validar autorización, captura, anulación, reembolso y contracargos | Producto/negocio y desarrollo | Cierra D02; necesario antes de dar por terminada la integración de pagos |
| Importes de comida, envío, servicio, comisión de comercio y tarifa ordinaria de R | Negocio | Determina montos y liquidaciones; las reglas de cancelación no fijan tarifas |
| Cobertura, horarios de compra y calendario administrativo de finanzas | Operación | Configura disponibilidad y responsables; soporte en vivo debe cubrir todos los pedidos activos |
| Requisitos documentales de alta y condiciones aceptadas por participantes | Operación y responsable local | Concreta F13 y los acuerdos que respaldan ajustes y medidas de cuenta |
| Campañas: financiador, aprobación, vigencia, elegibilidad, porcentaje/importe y topes | Administración y M si financia | Configura F17 sin combinar promociones ni aplicarlas fuera de comida |
| Proveedores de códigos, mapas y notificaciones; expiración e intentos de códigos | Desarrollo y operación | Concreta acceso, PIN y comunicaciones, conservando alternativas y revisión de fallos |
| Fechas de liquidación ordinaria de ventas y pagos normales a R | Negocio/finanzas | Separa estos calendarios del cierre mensual de incidencias; pagos excepcionales siguen manuales |

## 7. Fuentes y límites de la comparación

Consulta: 6 de noviembre de 2026. Son referencias de diseño, no un estándar único ni aprobación de condiciones legales para FlashDrop. Confirmar país de lanzamiento y acuerdos antes de publicar políticas de cobro, responsabilidad o tratamiento de datos.

- [Uber Eats · Managing order errors](https://merchants.ubereats.com/us/en/order-errors/): soporte centralizado, ajustes por errores, controles y posibilidad de disputar cargos al comercio. Página para EE. UU.; no trasladar automáticamente porcentajes ni plazos a Chile.
- [Uber Eats · Cancel my order](https://help.uber.com/ubereats/restaurants/article/cancel-my-order?nodeId=984a8b21-8b52-42a4-9105-f2c81dd6bc96): distingue cancelación antes de aceptación y preparación iniciada. Referencia de segmentación por etapa; FlashDrop debe aprobar su propia regla.
- [Uber Eats · My order was cancelled](https://help.uber.com/en/ubereats/restaurants/article/my-order-was-cancelled?nodeId=238af3f4-01ae-4e41-9256-d1c0f3710cc9): contempla falta de stock, instrucciones que no pueden cumplirse y problemas para contactar al destinatario.
- [Uber Eats · How to dispute an order error adjustment](https://www.uber.com/nz/en/blog/dispute-an-order-error/): revisión por pedido y evidencia; referencia de Nueva Zelanda. No se adopta automáticamente su plazo.
- [PedidosYa Chile · Condiciones generales](https://www.pedidosya.cl/terminos-y-condiciones), apartados 23.7–23.8: el texto indexado contempla devoluciones por productos afectados, cobro de ciertos montos atribuibles al comercio y reportes semanales. En ese apartado contractual “Cliente” se refiere al comercio contratante, distinto de “Usuario” comprador. La apertura directa devolvió 403; se contrastó el contenido disponible en el índice público, sin afirmar haber leído la página completa.

Los tiempos, modalidad de entrega, devoluciones y esquema mensual identificados como aprobados son decisiones de FlashDrop confirmadas por el usuario. Las fuentes respaldan patrones comparables, no todos los detalles de estas políticas. Los criterios generales de causa siguen sujetos a evidencia por caso. No existe evidencia revisada que permita afirmar que el cierre mensual sea el estándar predominante.
