// Nombres legibles de las acciones de la auditoría. Las que no están acá se muestran con su nombre interno.
const ACTIONS: Record<string, string> = {
  instalacion: "Instalación del portal",
  totp_activado: "2FA activado",
  user_create: "Cuenta creada",
  user_update: "Cuenta modificada",
  app_ticket_reply: "Respuesta a un reporte",
  app_ticket_update: "Cambio en un reporte",
  repartidor_bloqueado: "Repartidor bloqueado",
  repartidor_desbloqueado: "Repartidor desbloqueado",
  bloqueo_sin_confirmar: "Bloqueo sin confirmar",
  desbloqueo_sin_confirmar: "Desbloqueo sin confirmar",
  liberacion_reintentada: "Pedido de un repartidor bloqueado liberado",
  liberacion_sin_confirmar: "Liberación de pedido sin confirmar",
  restaurante_pausado: "Restaurante pausado",
  restaurante_reanudado: "Restaurante reanudado",
  pausa_sin_confirmar: "Pausa sin confirmar",
  reanudacion_sin_confirmar: "Reanudación sin confirmar",
};
export const auditActionLabel = (action: string) => ACTIONS[action] ?? action.replaceAll("_", " ");
