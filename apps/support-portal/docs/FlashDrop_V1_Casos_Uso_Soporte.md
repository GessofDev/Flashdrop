# Casos de uso · Perfiles de Soporte V1

Atención al cliente, Operaciones de pedidos y Supervisión tienen responsabilidades separadas. Finanzas ejecuta pagos excepcionales aprobados y concilia ajustes de comercios. Administración autoriza cortesías y decide medidas sobre repartidores. Los identificadores F y D remiten al [flujo integral V1](FlashDrop_V1_Flujo_Integral.md).

## Atención al cliente

| ID y objetivo | Inicio | Recorrido y resultado | Alternativas y excepciones | Fuente |
|---|---|---|---|---|
| ATC-01 Recibir y clasificar reporte | Consulta o reclamo por un pedido | Identifica pedido, clasifica motivo, registra antecedentes y comunica próximos pasos | Seguridad se atiende de inmediato. Si el pedido está bloqueado, deriva a Operaciones con contexto | F09, F10, F14 |
| ATC-02 Informar estado y opciones | Cliente solicita seguimiento | Consulta estado confirmado, explica ETA y opciones disponibles y registra comunicación | Si hay desfase, consulta a Operaciones antes de prometer fecha o resultado | F05, F06 |
| ATC-03 Investigar reclamo posterior | Cliente reporta faltante, incorrecto o no recepción | Reúne antecedentes, verifica ventana de 24 h y documenta impacto | Atiende excepciones tardías. Deriva riesgos alimentarios o cobros a su ruta. Sin evidencia suficiente, conserva responsable y fecha | F09, F10, D14 |
| ATC-04 Tramitar reembolso conforme a política | Incumplimiento confirmado | Identifica productos y saldo neto, documenta devolución parcial o total y aprueba si el caso es claro y cumple la política, hasta el saldo reembolsable. Si está disputado, lo deriva a Supervisión | La devolución se confirma con la pasarela. Si falta evidencia, mantener investigación. Cortesías pasan a Administración | F09, F11, D13, D15 |
| ATC-05 Comunicar resolución y recibir apelación | Resultado comunicado al cliente | Explica motivo y estado financiero. Registra apelación y deriva a otro revisor | Ventana de 7 días desde notificación válida. Excepciones tardías justificadas pasan a revisión humana | F14, F18 |
| ATC-06 Tramitar recuperación de cupón | Cancelación completa por falla o entrega inutilizable con devolución total | Verifica cupón y comunica resultado de recuperación | Si venció o terminó campaña, escala a Administración. Reembolso parcial conserva el cupón consumido | F17, D12 |

## Operaciones de pedidos

| ID y objetivo | Inicio | Recorrido y resultado | Alternativas y excepciones | Fuente |
|---|---|---|---|---|
| OPE-01 Resolver pedido activo bloqueado | Alerta o derivación | Revisa aceptación, preparación, asignación, retiro o ruta y coordina con comercio o repartidor | Extensión de búsqueda solo con consentimiento y comida apta. Respeta máximos de búsqueda y atraso | F04, F05, F06, D05 |
| OPE-02 Tramitar corrección de dirección | Cliente pide corregir destino | Verifica cobertura, viabilidad y recorrido. Soporte autoriza corrección conforme a política y comunica destino y ETA | Máximo 500 m adicionales sin recargo. Cambios mayores se revisan como cancelación | F06, D07 |
| OPE-03 Verificar entrega excepcional | PIN falla en entrega presencial | Reúne evidencia de presencia, pedido y destino. Eleva la evidencia a Supervisión para que autorice la verificación excepcional | Si no se acredita entrega, mantener incidencia y aplicar ruta de entrega fallida | F07, D08 |
| OPE-04 Resolver ausencia o entrega fallida | Repartidor reporta no entrega | Verifica llegada válida, dirección, 5 minutos y 2 intentos. Determina causa y coordina disposición segura | Ante GPS o comunicación fallidos, investigar. Retorno solo si excepcional, seguro, útil y coordinado | F07, D09, D10 |
| OPE-05 Gestionar cancelación operativa | Falla, imposibilidad o vencimiento del plazo | Verifica causa y estado, coordina custodia, comunica a afectados y genera devolución según reglas | Si hubo entrega validada o se confirmó otra transición, consultar el estado vigente. Registrar efectos financieros aparte | F05, F06, F08, F15 |
| OPE-06 Documentar pago excepcional | Espera, viaje frustrado, cancelación o retorno | Recoge evidencia, importe propuesto y motivo. Remite a Supervisión para decisión manual. Finanzas ejecuta si se aprueba | Mantener caso pendiente si faltan antecedentes. Evitar doble pago ante respuesta incierta | F16, D11 |
| OPE-07 Coordinar incidente de seguridad | Riesgo personal o alimentario | Prioriza atención inmediata, detiene acción insegura y escala a Supervisión o Administración según gravedad | Conservar evidencia y separar investigación de devolución al comprador | F10 |

## Supervisión

| ID y objetivo | Inicio | Recorrido y resultado | Alternativas y excepciones | Fuente |
|---|---|---|---|---|
| SUP-01 Gestionar escalamiento y traspaso | Alerta por riesgo, bloqueo o vencimiento de meta | Confirma responsable, prioriza y coordina respuesta. Escala a Administración si corresponde | Seguridad inmediata, activo bloqueado hasta 2 min, posterior hasta 24 h como objetivos de primera atención | F10, F14, D13 |
| SUP-02 Revisar resolución impugnada | Apelación de cliente o repartidor | Asigna o realiza revisión independiente, justifica resultado y comunica | Revisor distinto al original. Si faltan antecedentes, mantener seguimiento. Ajustes monetarios respetan saldo y autorizaciones | F18, D14 |
| SUP-03 Revisar caso complejo | Evidencia contradictoria, atribución disputada o resultado incierto | Comprueba evidencia y política, corrige ruta o deriva a Administración o Finanzas | Cortesía anticipada requiere Administración. Un pago incierto exige conciliar antes de repetir | F09, F11, F14, D13 |
| SUP-05 Autorizar verificación excepcional | Operaciones documenta falla de PIN | Revisa evidencia y autoriza o rechaza la excepción. Registra motivo y comunica a Operaciones | Si la evidencia no acredita la entrega, aplicar ruta de entrega fallida | F07, D08 |
| SUP-06 Decidir pago excepcional | Operaciones presenta evidencia e importe | Decide manualmente y registra importe y motivo. Remite los aprobados a Finanzas | Si faltan antecedentes, devuelve el caso con seguimiento | F16, D11 |
| SUP-04 Mantener continuidad operativa | Cambio de turno o caída de servicio | Verifica cola, responsables, pendientes y próximo contacto. Coordina escalamiento | Mientras existan pedidos activos, mantener atención en vivo. Finanzas no urgentes en horario administrativo | F14, D13 |

## Matriz de decisiones

| Acción | Prepara o investiga | Decide o autoriza | Ejecuta o confirma |
|---|---|---|---|
| Reembolso conforme a política | Atención al cliente | Atención al cliente aprueba casos claros conforme a política. Supervisión revisa los disputados | Pasarela confirma el resultado real. Finanzas concilia excepciones |
| Entrega excepcional por falla del PIN | Operaciones de pedidos | Supervisión | Operaciones coordina y registra la verificación |
| Pago excepcional al repartidor | Operaciones de pedidos | Supervisión | Finanzas ejecuta y registra comprobante |
| Cortesía anticipada o adicional | Soporte | Administración | Según beneficio autorizado |
| Medida por conducta del repartidor | Soporte aporta evidencia | Administración | Administración registra la medida y Operaciones coordina continuidad |
| Conciliación mensual de ajustes firmes | Finanzas | Administración acuerda pago o arrastre si falta saldo | Finanzas concilia y registra |
| Apelación | Atención registra y Supervisión asigna | Otra persona autorizada | Perfil competente aplica el resultado y registra trazabilidad |
