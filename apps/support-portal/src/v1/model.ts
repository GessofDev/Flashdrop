import type { Order, Incident, Participant } from "../types";
export const ROLE_LABELS = {
  atencion: "Atención al cliente",
  operaciones: "Operaciones de pedidos",
  supervision: "Supervisión",
  admin: "Administración",
  finanzas: "Finanzas",
  analisis: "Análisis",
} as const;
export type Role = keyof typeof ROLE_LABELS;
export interface User {
  id: string;
  name: string;
  email: string;
  role: Role;
  active: boolean;
  /** Tiene el segundo factor (2FA) activo. */
  totp?: boolean;
}
export const PERMISSIONS = {
  sample_order_create: ["admin", "operaciones"],
  incident_create: ["atencion", "operaciones", "supervision"],
  incident_take: ["atencion", "operaciones", "supervision"],
  incident_note: ["atencion", "operaciones", "supervision"],
  incident_notify: ["atencion", "supervision"],
  incident_resolve: ["atencion", "operaciones", "supervision"],
  incident_appeal: ["atencion", "supervision"],
  incident_review: ["supervision"],
  order_contact: ["atencion", "operaciones", "supervision"],
  order_address: ["operaciones", "supervision"],
  order_stage: ["operaciones"],
  order_assign: ["operaciones", "supervision"],
  order_cancel: ["operaciones", "supervision"],
  search_extend: ["operaciones"],
  pin_request: ["operaciones"],
  pin_decide: ["supervision"],
  payout_request: ["operaciones"],
  payout_decide: ["supervision"],
  payout_paid: ["finanzas"],
  refund_request: ["atencion", "supervision"],
  refund_approve: ["atencion", "supervision"],
  adjustment_create: ["finanzas"],
  adjustment_notify: ["finanzas"],
  adjustment_dispute: ["finanzas", "supervision"],
  adjustment_decide: ["admin"],
  settlement_close: ["finanzas"],
  receivable_agree: ["admin"],
  participant_document: ["admin"],
  participant_approve: ["admin"],
  participant_suspend: ["admin"],
  participant_reactivate: ["admin"],
  campaign_create: ["admin"],
  campaign_update: ["admin"],
  courtesy_request: ["atencion", "supervision"],
  courtesy_decide: ["admin"],
  participant_create: ["admin"],
  user_create: ["admin"],
  user_update: ["admin"],
} as const;
/** Quién ve la auditoría completa. */
export const AUDIT_ROLES: readonly Role[] = ["admin", "supervision"];
/** Quién consulta los datos de la app (reportes, pedidos, repartidores, restaurantes) y quién puede bloquear o pausar. El servidor también lo exige. */
export const APP_DATA_ROLES: readonly Role[] = ["atencion", "operaciones", "supervision", "admin"];
export const SUPPORT_ACTION_ROLES: readonly Role[] = ["supervision", "admin"];
export type Action = keyof typeof PERMISSIONS;
export function can(role: Role, action: Action) {
  return (PERMISSIONS[action] as readonly string[]).includes(role);
}
export type Stage =
  | "en_preparacion"
  | "listo"
  | "retirado"
  | "en_destino"
  | "entregado"
  | "cancelado";
export interface V1Order extends Order {
  stage: Stage;
  etaAt: number;
  searchStartedAt: number | null;
  extensionAccepted: boolean;
  arrivalAt: number | null;
  contacts: { at: number; recipient: string; channel: string; note: string }[];
  sample: boolean;
}
export interface Case extends Incident {
  receivedAt?: number;
  firstResponseAt?: number;
  slaEscalated?: boolean;
  immediateRisk?: boolean;
  ownerId?: string;
  resolvedBy?: string;
  notifiedAt?: number;
  appealed?: boolean;
  originalResolver?: string;
  nextFollowUp?: string;
}
export interface Refund {
  id: string;
  orderId: string;
  amount: number;
  food: number;
  delivery: number;
  service: number;
  reason: string;
  disputed: boolean;
  responsibility: string;
  status: "en_revision" | "aprobado_pendiente_pasarela";
  createdBy: string;
  approvedBy?: string;
  createdAt: number;
}
export interface Payout {
  id: string;
  orderId: string;
  courier: string;
  amount: number;
  reason: string;
  status:
    "pendiente_supervision" | "aprobado" | "rechazado" | "pago_registrado";
  createdBy: string;
  decidedBy?: string;
  reference?: string;
  paidAt?: number;
}
export interface PinRequest {
  id: string;
  orderId: string;
  reason: string;
  createdBy: string;
  status: "pendiente" | "autorizado" | "rechazado";
  decidedBy?: string;
}
export interface Adjustment {
  id: string;
  refundId: string;
  merchant: string;
  amount: number;
  reason: string;
  status:
    | "notificacion_pendiente"
    | "notificado"
    | "disputado"
    | "firme"
    | "revertido"
    | "conciliado";
  notifiedAt?: number;
  noticeReference?: string;
  firmAt?: number;
}
export interface Settlement {
  id: string;
  period: string;
  merchant: string;
  amount: number;
  availableBalance: number;
  applied: number;
  receivable: number;
  reference: string;
  agreement?: string;
}
export interface Audit {
  id: string;
  at: number;
  actor: string;
  action: string;
  entity: string;
  reason: string;
  hash: string;
  previousHash: string;
}
export interface Campaign {
  id: string;
  name: string;
  financier: "flashdrop" | "comercio";
  merchant?: string;
  type: "fijo" | "porcentaje";
  value: number;
  minimum: number;
  cap: number;
  startsAt: string;
  endsAt: string;
  approvalReference?: string;
  active: boolean;
}
export interface Courtesy {
  id: string;
  orderId: string;
  kind: "adicional" | "anticipada" | "cupon_vencido";
  amount: number;
  reason: string;
  status: "pendiente_administracion" | "autorizado" | "rechazado";
  createdBy: string;
  decidedBy?: string;
  decision?: string;
}
export interface Data {
  campaigns: Campaign[];
  courtesies: Courtesy[];
  orders: V1Order[];
  incidents: Case[];
  participants: Participant[];
  refunds: Refund[];
  payouts: Payout[];
  pins: PinRequest[];
  adjustments: Adjustment[];
  settlements: Settlement[];
}
export interface AuditPage {
  items: Audit[];
  page: number;
  total: number;
  totalPages: number;
  /** Valores para los filtros. */
  actors: string[];
  actions: string[];
}
export interface Snapshot extends Data {
  demoMode: boolean;
  revision: number;
  user: User;
  users: User[];
  serverTime: number;
  metrics: {
    orders: number;
    active: number;
    incidents: number;
    approvedRefunds: number;
    paidPayouts: number;
  };
}
export const STAGE_LABELS: Record<Stage, string> = {
  en_preparacion: "En preparación",
  listo: "Listo para retiro",
  retirado: "Retirado y en ruta",
  en_destino: "En destino",
  entregado: "Entregado",
  cancelado: "Cancelado",
};
export const CLP = (value: number) =>
  new Intl.NumberFormat("es-CL", {
    style: "currency",
    currency: "CLP",
    maximumFractionDigits: 0,
  }).format(value);
