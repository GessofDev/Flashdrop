export type Criticality = 'critical' | 'warning' | 'nominal';

export type UserRole = 'soporte' | 'analisis' | 'admin';

export type OrderStatus = 'en_cocina' | 'asignando' | 'en_ruta' | 'entregado' | 'cancelado';

export interface OrderItem {
  name: string;
  qty: number;
  price: number;
}

export interface OrderTimelineEvent {
  time: string;
  title: string;
  note: string;
  status: Criticality;
}

export interface Order {
  id: string;
  criticality: Criticality;
  criticalityReason: string;
  status: OrderStatus;
  createdAt: string;
  etaOriginal: string;
  etaEstimated: string;
  delayMinutes: number; // positive = delayed, 0 = on time
  zone: 'Providencia' | 'Las Condes' | 'Santiago Centro' | 'Ñuñoa';
  merchant: {
    name: string;
    address: string;
    phone: string;
    rut: string;
    prepTimeAvg: number;
  };
  courier?: {
    id: string;
    name: string;
    vehicle: string;
    plate: string;
    phone: string;
    rating: number;
    status: 'detenido' | 'en_movimiento' | 'en_local';
  };
  customer: {
    name: string;
    address: string;
    unit?: string;
    phone: string;
    pinRequired: boolean;
  };
  financials: {
    foodSubtotal: number;
    deliveryFee: number;
    serviceFee: number;
    tip: number;
    totalClp: number;
    paymentMethod: string;
    cardMasked: string;
  };
  items: OrderItem[];
  diagnosis: {
    problemSummary: string;
    rootCause: string;
    impactSummary: string;
    suggestedResolution: string;
    trafficDelay: boolean;
  };
  timeline: OrderTimelineEvent[];
  incidentId?: string;
}

export type IncidentCategory = 'demora' | 'entrega' | 'pedido_incorrecto' | 'cobro' | 'acceso_cuenta';
export type IncidentStatus = 'abierto' | 'en_atencion' | 'resuelto' | 'cerrado';
export type IncidentPriority = 'alta' | 'media' | 'baja';

export interface IncidentCommunication {
  id: string;
  timestamp: string;
  recipientType: 'cliente' | 'repartidor' | 'comercio';
  recipientName: string;
  channel: 'llamada' | 'whatsapp' | 'push' | 'correo';
  summary: string;
  agent: string;
}

export interface Incident {
  id: string;
  orderId: string;
  criticality: Criticality;
  category: IncidentCategory;
  status: IncidentStatus;
  priority: IncidentPriority;
  createdAt: string;
  updatedAt: string;
  originChannel: 'llamada_repartidor' | 'llamada_cliente' | 'whatsapp_soporte' | 'app_repartidor';
  responsibleAgent: string;
  title: string;
  description: string;
  supportNotes: string;
  evidenceUrl?: string;
  evidenceMetadata?: string;
  communications: IncidentCommunication[];
  resolution?: {
    resolvedAt: string;
    code: string;
    solutionSummary: string;
    informedChannel: string;
    agent: string;
  };
  reopenHistory?: {
    reopenedAt: string;
    reason: string;
    agent: string;
  }[];
  hashSha256: string;
}

export interface ParticipantDocument {
  name: string;
  status: 'validado' | 'pendiente' | 'rechazado';
  issuedBy: string;
  expiresOn?: string;
}

export interface Participant {
  id: string;
  type: 'comercio' | 'repartidor';
  criticality: Criticality;
  name: string;
  rut: string;
  zone: string;
  address?: string;
  status: 'activo' | 'en_revision' | 'suspendido';
  phoneMasked: string;
  documents: ParticipantDocument[];
  suspensionReason?: string;
  category?: string;
  operatingHours?: string;
  rating: number;
  completedDeliveries: number;
  slaRate: number;
  settlementAccount: string;
  pendingAmountClp: number;
}

export interface AuditLogEntry {
  id: string;
  timestamp: string;
  author: string;
  authorId: string;
  action: string;
  entityAffected: string;
  entityType: 'Pedido' | 'Comercio' | 'Repartidor' | 'Incidente' | 'Credencial';
  reason: string;
  verificationHash: string;
}
