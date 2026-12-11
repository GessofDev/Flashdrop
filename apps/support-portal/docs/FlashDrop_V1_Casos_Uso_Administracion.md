# Casos de uso · Administración V1

Alcance funcional requerido para Administración. Finanzas es un perfil independiente. Los identificadores F y D remiten al [flujo integral V1](FlashDrop_V1_Flujo_Integral.md).

| ID y objetivo | Inicio | Recorrido y resultado | Alternativas y excepciones | Fuente |
|---|---|---|---|---|
| ADM-01 Gestionar acceso interno | Alta, cambio o salida de una persona | Asigna o revoca permisos por función y registra actor, motivo y vigencia | Si falta autorización o el perfil cambió, bloquear confirmación y conservar trazabilidad | F13, F14 |
| ADM-02 Autorizar alta de participante | Comercio o repartidor presenta solicitud | Revisa identidad, documentación, requisitos y datos operativos. Registra autorización o devolución para subsanar | Mantener pendiente si faltan antecedentes y registrar motivo de rechazo si corresponde | F13 |
| ADM-03 Suspender o reactivar participante | Incumplimiento confirmado o causa corregida | Verifica evidencia, registra medida y coordina continuidad de pedidos activos con Operaciones | Revisar corrección antes de reactivar. Mantener obligaciones, devoluciones y evidencia abiertas hasta resolución | F13 |
| ADM-04 Resolver conducta del repartidor | Soporte deriva falla atribuida a repartidor | Revisa evidencia, escucha su versión y decide advertencia, capacitación o suspensión | Si falta evidencia, registrar seguimiento. Sin descuento automático. La devolución al cliente sigue por separado | F09, F10, D11 |
| ADM-05 Autorizar cortesía | Soporte eleva un pedido de compensación adicional | Revisa motivo e importe o beneficio, aprueba o rechaza y registra la decisión por separado | Si es anticipada, conservar la investigación pendiente. El beneficio no reemplaza un reembolso aprobado | F09, F11, D13 |
| ADM-06 Resolver excepción de cupón | Cupón recuperable venció o terminó su campaña | Revisa solicitud de Soporte, documenta decisión y comunica resultado | Beneficio nuevo solo con autorización. La devolución monetaria sigue su curso | F17, D12 |
| ADM-07 Gestionar campañas | Se propone promoción de FlashDrop o un comercio | Define financiador, vigencia, condiciones y tope. Si financia comercio, registra su aprobación. Publica y audita cambios | Una promoción por pedido, solo sobre comida. Guardar versión aplicada a cada compra | F17, D12 |
| ADM-08 Revisar exposición por comercio | Revisión administrativa diaria | Consulta adelantos, ajustes, disputas y saldos. Registra seguimiento y decisiones | Sin pausa automática por monto. El ajuste disputado se mantiene separado de firmes | F12, D16 |
| ADM-09 Acordar saldo insuficiente | Finanzas reporta cuenta por cobrar al cierre | Revisa saldo y acuerda pago o arrastre con el comercio. Remite acuerdo a Finanzas para registrar y conciliar | Mantener referencia original para evitar doble cargo. La devolución al cliente sigue su curso | F12, D16 |
| ADM-10 Atender escalamiento o apelación asignada | Incidente supera objetivo o se requiere otra persona | Toma responsabilidad si se asigna, revisa antecedentes y registra decisión motivada | Si es apelación, el revisor debe ser distinto de quien resolvió originalmente. Si faltan antecedentes, asignar seguimiento | F14, F18, D13, D14 |
| ADM-11 Consultar auditoría operativa | Revisión de decisión, acceso o incidencia | Consulta historial por actor, pedido o participante y verifica cambios, justificación y referencias | Distinguir decisión aprobada de ejecución confirmada. Respetar permisos de lectura por función | F14, F15 |

ADM-01, ADM-07 y ADM-11 describen capacidades requeridas propuestas para la V1. El reparto específico de acceso a datos y la configuración de campañas se concretan en el diseño de permisos.
