import React, { useState } from 'react';
import { Order, UserRole, Incident, IncidentCategory, IncidentPriority } from '../types';
import {
  X,
  AlertTriangle,
  PhoneCall,
  UserCheck,
  Send,
  FileCheck2,
  CheckCircle,
  Clock,
  RotateCcw,
  ShieldAlert,
  MapPin,
  Store,
  Bike,
  User,
  MessageSquare,
  Lock,
  Phone,
} from 'lucide-react';

interface SupportResolutionModalProps {
  order: Order;
  isOpen: boolean;
  onClose: () => void;
  userRole: UserRole;
  onActionComplete: (toastTitle: string, toastMessage: string, iconType: 'success' | 'warning' | 'info') => void;
  onUpdateOrder: (updatedOrder: Order) => void;
  onAddAuditLog: (action: string, entity: string, reason: string) => void;
}

type ActionTab = 'understand' | 'contact' | 'reassign' | 'notify_delay' | 'resolve' | 'reopen';

export const SupportResolutionModal: React.FC<SupportResolutionModalProps> = ({
  order,
  isOpen,
  onClose,
  userRole,
  onActionComplete,
  onUpdateOrder,
  onAddAuditLog,
}) => {
  const [activeTab, setActiveTab] = useState<ActionTab>('understand');

  // Contact form state
  const [contactRecipient, setContactRecipient] = useState<'cliente' | 'repartidor' | 'comercio'>('cliente');
  const [contactChannel, setContactChannel] = useState<'llamada' | 'whatsapp' | 'push' | 'correo'>('llamada');
  const [contactNotes, setContactNotes] = useState('');

  // Reassign form state
  const [selectedCourierId, setSelectedCourierId] = useState('REP-084');
  const [reassignReason, setReassignReason] = useState('Repartidor actual bloqueado por obras viales.');

  // Notify delay form state
  const [additionalMinutes, setAdditionalMinutes] = useState(15);
  const [delayCustomerMessage, setDelayCustomerMessage] = useState(
    'Estimado/a cliente, debido a contingencia vial en Av. Tobalaba, su pedido presenta una demora estimada. El repartidor ya coordina acceso alternativo.'
  );

  // Close incident form state
  const [resolutionCode, setResolutionCode] = useState('LOG-RES-941A');
  const [solutionSummary, setSolutionSummary] = useState(
    'Se coordinó ingreso por portón lateral B (calle Los Leones) con conserjería y cliente aceptó entrega asistida.'
  );
  const [informedChannel, setInformedChannel] = useState('Llamada Telefónica');

  // Reopen form state
  const [reopenReason, setReopenReason] = useState('');

  // Unmasked phone toggle
  const [phoneUnmasked, setPhoneUnmasked] = useState(false);

  if (!isOpen) return null;

  const nearbyCouriers = [
    { id: 'REP-084', name: 'Claudio Reyes', vehicle: 'Bicicleta Eléctrica Trek', etaMin: 4, rating: 4.92, zone: 'Providencia' },
    { id: 'REP-312', name: 'Jorge Albornoz', vehicle: 'Moto Yamaha FZ25', etaMin: 7, rating: 4.98, zone: 'Providencia' },
    { id: 'REP-119', name: 'Camila Soto', vehicle: 'Scooter Segway', etaMin: 9, rating: 4.88, zone: 'Santiago Centro' },
  ];

  const handleRecordCommunication = () => {
    if (!contactNotes.trim()) {
      alert('Por favor ingrese un resumen de la comunicación realizada.');
      return;
    }

    const recipientName =
      contactRecipient === 'cliente'
        ? order.customer.name
        : contactRecipient === 'repartidor'
        ? order.courier?.name || 'Repartidor'
        : order.merchant.name;

    const newTimelineEvent = {
      time: new Date().toTimeString().substring(0, 5),
      title: `Contacto realizado con ${contactRecipient}`,
      note: `Canal: ${contactChannel.toUpperCase()} · ${contactNotes}`,
      status: 'nominal' as const,
    };

    const updated = {
      ...order,
      timeline: [newTimelineEvent, ...order.timeline],
    };

    onUpdateOrder(updated);
    onAddAuditLog(
      `Registro Comunicación (${contactChannel})`,
      `${order.id} - ${recipientName}`,
      contactNotes
    );
    onActionComplete(
      'Comunicación Asentada en Auditoría',
      `Contacto con ${recipientName} registrado exitosamente.`,
      'success'
    );
    setContactNotes('');
    setActiveTab('understand');
  };

  const handleReassignCourier = () => {
    const courier = nearbyCouriers.find((c) => c.id === selectedCourierId);
    if (!courier) return;

    const newTimelineEvent = {
      time: new Date().toTimeString().substring(0, 5),
      title: `Reasignado a ${courier.name}`,
      note: `Motivo: ${reassignReason} · Vehículo: ${courier.vehicle}`,
      status: 'warning' as const,
    };

    const updated: Order = {
      ...order,
      courier: {
        id: courier.id,
        name: courier.name,
        vehicle: courier.vehicle,
        plate: 'N/A',
        phone: '+56 9 6650 1192',
        rating: courier.rating,
        status: 'en_movimiento',
      },
      criticality: 'warning',
      criticalityReason: `Reasignado a ${courier.name} · En ruta de recogida rápida`,
      timeline: [newTimelineEvent, ...order.timeline],
    };

    onUpdateOrder(updated);
    onAddAuditLog(
      'Reasignación de Repartidor',
      `${order.id} → ${courier.name}`,
      reassignReason
    );
    onActionComplete(
      'Repartidor Reasignado',
      `Pedido asignado a ${courier.name}. Arribo estimado en ${courier.etaMin} minutos.`,
      'success'
    );
    setActiveTab('understand');
  };

  const handleNotifyDelay = () => {
    const newEstimatedTime = '14:45';
    const newTimelineEvent = {
      time: new Date().toTimeString().substring(0, 5),
      title: `Notificación de demora al cliente (+${additionalMinutes} min)`,
      note: `Mensaje: "${delayCustomerMessage}"`,
      status: 'warning' as const,
    };

    const updated = {
      ...order,
      etaEstimated: newEstimatedTime,
      delayMinutes: order.delayMinutes + additionalMinutes,
      timeline: [newTimelineEvent, ...order.timeline],
    };

    onUpdateOrder(updated);
    onAddAuditLog(
      'Notificación de Demora',
      `${order.id} - ${order.customer.name}`,
      `Ajuste de ETA +${additionalMinutes} min. Mensaje enviado.`
    );
    onActionComplete(
      'Cliente Notificado',
      `Se envió aviso de demora y nuevo ETA a ${order.customer.name}.`,
      'info'
    );
    setActiveTab('understand');
  };

  const handleResolveIncident = () => {
    const newTimelineEvent = {
      time: new Date().toTimeString().substring(0, 5),
      title: `Incidente resuelto (${resolutionCode})`,
      note: `${solutionSummary} · Informado vía ${informedChannel}`,
      status: 'nominal' as const,
    };

    const updated: Order = {
      ...order,
      criticality: 'nominal',
      criticalityReason: `Caso resuelto con asistencia de soporte · Código ${resolutionCode}`,
      status: 'en_ruta',
      timeline: [newTimelineEvent, ...order.timeline],
    };

    onUpdateOrder(updated);
    onAddAuditLog(
      `Resolución de Caso (${resolutionCode})`,
      `${order.id} / ${order.incidentId || '#INC-402'}`,
      solutionSummary
    );
    onActionComplete(
      'Incidente Resuelto y Cerrado',
      `El caso fue resuelto con código ${resolutionCode}. Asentado en auditoría inmutable.`,
      'success'
    );
    setActiveTab('understand');
  };

  const handleReopenIncident = () => {
    if (!reopenReason.trim()) {
      alert('Debe ingresar un fundamento o motivo obligatorio para reabrir el caso.');
      return;
    }

    const newTimelineEvent = {
      time: new Date().toTimeString().substring(0, 5),
      title: `Reapertura justificada de caso`,
      note: `Motivo: ${reopenReason} · Reabierto por Valentina Morales`,
      status: 'critical' as const,
    };

    const updated: Order = {
      ...order,
      criticality: 'critical',
      criticalityReason: `Caso reabierto: ${reopenReason}`,
      timeline: [newTimelineEvent, ...order.timeline],
    };

    onUpdateOrder(updated);
    onAddAuditLog(
      'Reapertura de Caso',
      `${order.id} / ${order.incidentId || '#INC-402'}`,
      reopenReason
    );
    onActionComplete(
      'Caso Reabierto con Éxito',
      'El incidente volvió a estado Activo y se alertó a la jefatura de operaciones.',
      'warning'
    );
    setReopenReason('');
    setActiveTab('understand');
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-xs">
      <div className="bg-white rounded-2xl shadow-xl w-full max-w-4xl max-h-[90vh] flex flex-col overflow-hidden border border-slate-200">
        {/* Header with Traffic Light indicator */}
        <div className="px-6 py-4 bg-slate-50 border-b border-slate-200 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div
              className={`w-3.5 h-3.5 rounded-full ${
                order.criticality === 'critical'
                  ? 'bg-red-600 animate-pulse'
                  : order.criticality === 'warning'
                  ? 'bg-amber-500'
                  : 'bg-emerald-600'
              }`}
            ></div>
            <div>
              <div className="flex items-center gap-2">
                <span className="font-mono text-base font-bold text-slate-900">
                  {order.id}
                </span>
                <span
                  className={`text-xs font-semibold px-2 py-0.5 rounded-full border ${
                    order.criticality === 'critical'
                      ? 'bg-red-100 text-red-800 border-red-200'
                      : order.criticality === 'warning'
                      ? 'bg-amber-100 text-amber-900 border-amber-200'
                      : 'bg-emerald-100 text-emerald-800 border-emerald-200'
                  }`}
                >
                  {order.criticality === 'critical'
                    ? `Crítico (+${order.delayMinutes} min)`
                    : order.criticality === 'warning'
                    ? `En Riesgo (+${order.delayMinutes} min)`
                    : 'Nominal'}
                </span>
                <span className="text-xs text-slate-500 font-mono">
                  {order.zone} · Zona RM
                </span>
              </div>
              <p className="text-xs text-slate-600 mt-0.5 font-medium">
                {order.merchant.name} → {order.customer.name}
              </p>
            </div>
          </div>

          <button
            onClick={onClose}
            className="p-1.5 text-slate-400 hover:text-slate-700 hover:bg-slate-200 rounded-lg transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Action Navigation Tabs */}
        <div className="flex items-center gap-1 px-6 pt-3 bg-white border-b border-slate-200 overflow-x-auto">
          <button
            onClick={() => setActiveTab('understand')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'understand'
                ? 'border-amber-600 text-amber-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <AlertTriangle className="w-4 h-4 text-amber-600" />
            <span>1. Entender el Problema</span>
          </button>

          <button
            onClick={() => setActiveTab('contact')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'contact'
                ? 'border-amber-600 text-amber-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <PhoneCall className="w-4 h-4 text-blue-600" />
            <span>2. Contactar y Registrar</span>
          </button>

          <button
            onClick={() => setActiveTab('reassign')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'reassign'
                ? 'border-amber-600 text-amber-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <UserCheck className="w-4 h-4 text-purple-600" />
            <span>3. Reasignar Repartidor</span>
          </button>

          <button
            onClick={() => setActiveTab('notify_delay')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'notify_delay'
                ? 'border-amber-600 text-amber-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <Clock className="w-4 h-4 text-amber-600" />
            <span>4. Notificar Demora</span>
          </button>

          <button
            onClick={() => setActiveTab('resolve')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'resolve'
                ? 'border-emerald-600 text-emerald-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <CheckCircle className="w-4 h-4 text-emerald-600" />
            <span>5. Cerrar con Solución</span>
          </button>

          <button
            onClick={() => setActiveTab('reopen')}
            className={`flex items-center gap-2 px-3 py-2 text-xs font-semibold border-b-2 transition-colors whitespace-nowrap ${
              activeTab === 'reopen'
                ? 'border-red-600 text-red-900'
                : 'border-transparent text-slate-600 hover:text-slate-900'
            }`}
          >
            <RotateCcw className="w-4 h-4 text-red-600" />
            <span>Reabrir Caso</span>
          </button>
        </div>

        {/* Modal Body */}
        <div className="flex-1 overflow-y-auto p-6 bg-slate-50/50">
          {/* TAB 1: UNDERSTAND THE PROBLEM */}
          {activeTab === 'understand' && (
            <div className="flex flex-col gap-5">
              {/* Diagnosis Box */}
              <div className="bg-red-50/70 border border-red-200/80 rounded-xl p-4 flex flex-col gap-2">
                <div className="flex items-center gap-2 text-red-900 font-semibold text-xs uppercase tracking-wider">
                  <ShieldAlert className="w-4 h-4 text-red-600" />
                  <span>Diagnóstico Operativo de Raíz</span>
                </div>
                <p className="text-sm font-semibold text-slate-900 leading-relaxed">
                  {order.diagnosis.problemSummary}
                </p>
                <div className="text-xs text-slate-700 bg-white/80 p-2.5 rounded-lg border border-red-100 mt-1">
                  <strong className="text-slate-900">Causa Raíz: </strong>
                  {order.diagnosis.rootCause}
                </div>
                <div className="text-xs text-slate-700 bg-amber-50/90 p-2.5 rounded-lg border border-amber-200">
                  <strong className="text-amber-900">Solución recomendada para soporte: </strong>
                  {order.diagnosis.suggestedResolution}
                </div>
              </div>

              {/* Stakeholders Cards Strip */}
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                {/* Merchant */}
                <div className="bg-white p-3.5 rounded-xl border border-slate-200 shadow-xs flex flex-col justify-between">
                  <div>
                    <div className="flex items-center justify-between text-slate-500 text-xs mb-1">
                      <span className="font-semibold uppercase tracking-wider text-[10px]">Comercio</span>
                      <Store className="w-3.5 h-3.5 text-amber-600" />
                    </div>
                    <span className="font-semibold text-xs text-slate-900 block leading-tight">
                      {order.merchant.name}
                    </span>
                    <span className="text-[11px] text-slate-500 block mt-1">
                      {order.merchant.address}
                    </span>
                  </div>
                  <div className="pt-2 mt-2 border-t border-slate-100 flex items-center justify-between text-xs">
                    <span className="text-slate-500 font-mono text-[11px]">RUT: {order.merchant.rut}</span>
                    <button
                      onClick={() => {
                        setContactRecipient('comercio');
                        setActiveTab('contact');
                      }}
                      className="text-amber-700 hover:underline font-semibold text-[11px]"
                    >
                      Llamar local
                    </button>
                  </div>
                </div>

                {/* Courier */}
                <div className="bg-white p-3.5 rounded-xl border border-slate-200 shadow-xs flex flex-col justify-between">
                  <div>
                    <div className="flex items-center justify-between text-slate-500 text-xs mb-1">
                      <span className="font-semibold uppercase tracking-wider text-[10px]">Repartidor en Ruta</span>
                      <Bike className="w-3.5 h-3.5 text-blue-600" />
                    </div>
                    <span className="font-semibold text-xs text-slate-900 block leading-tight">
                      {order.courier ? order.courier.name : 'Sin repartidor asignado'}
                    </span>
                    <span className="text-[11px] text-slate-500 block mt-1">
                      {order.courier ? `${order.courier.vehicle} · Patente: ${order.courier.plate}` : 'Esperando asignación'}
                    </span>
                  </div>
                  <div className="pt-2 mt-2 border-t border-slate-100 flex items-center justify-between text-xs">
                    <span className="font-mono text-[11px] text-slate-600">
                      {order.courier ? (phoneUnmasked ? order.courier.phone : '+56 9 **** 8940') : 'N/A'}
                    </span>
                    {order.courier && (
                      <button
                        onClick={() => {
                          setContactRecipient('repartidor');
                          setActiveTab('contact');
                        }}
                        className="text-blue-700 hover:underline font-semibold text-[11px]"
                      >
                        Contactar
                      </button>
                    )}
                  </div>
                </div>

                {/* Customer */}
                <div className="bg-white p-3.5 rounded-xl border border-slate-200 shadow-xs flex flex-col justify-between">
                  <div>
                    <div className="flex items-center justify-between text-slate-500 text-xs mb-1">
                      <span className="font-semibold uppercase tracking-wider text-[10px]">Cliente Final</span>
                      <User className="w-3.5 h-3.5 text-emerald-600" />
                    </div>
                    <span className="font-semibold text-xs text-slate-900 block leading-tight">
                      {order.customer.name}
                    </span>
                    <span className="text-[11px] text-slate-500 block mt-1">
                      {order.customer.address} {order.customer.unit && `(${order.customer.unit})`}
                    </span>
                  </div>
                  <div className="pt-2 mt-2 border-t border-slate-100 flex items-center justify-between text-xs">
                    <span className="font-mono text-[11px] text-slate-600">
                      {phoneUnmasked ? order.customer.phone : '+56 9 **** 4321'}
                    </span>
                    <button
                      onClick={() => setPhoneUnmasked(!phoneUnmasked)}
                      className="text-slate-600 hover:text-slate-900 text-[10px] font-semibold underline"
                      title="Ley 21.719 - Revelar número para soporte operativo"
                    >
                      {phoneUnmasked ? 'Ocultar' : 'Ver número'}
                    </button>
                  </div>
                </div>
              </div>

              {/* Order Timeline */}
              <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex flex-col gap-3">
                <span className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                  Bitácora Cronológica de Entrega
                </span>
                <div className="flex flex-col gap-2.5">
                  {order.timeline.map((evt, idx) => (
                    <div key={idx} className="flex items-start gap-3 text-xs">
                      <span className="font-mono text-slate-400 font-semibold w-12 shrink-0">
                        {evt.time}
                      </span>
                      <span
                        className={`w-2 h-2 rounded-full mt-1 shrink-0 ${
                          evt.status === 'critical'
                            ? 'bg-red-600'
                            : evt.status === 'warning'
                            ? 'bg-amber-500'
                            : 'bg-emerald-600'
                        }`}
                      ></span>
                      <div className="flex flex-col flex-1">
                        <span className="font-semibold text-slate-900">{evt.title}</span>
                        <span className="text-slate-500 text-[11px]">{evt.note}</span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {/* Action Toolbar to pick resolution path */}
              <div className="flex items-center justify-between p-3.5 bg-amber-50 border border-amber-200 rounded-xl">
                <div className="flex items-center gap-2">
                  <span className="font-semibold text-xs text-amber-950">
                    ¿Qué acción desea realizar para atender esta orden?
                  </span>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => setActiveTab('contact')}
                    className="px-3 py-1.5 bg-white text-slate-900 border border-slate-200 hover:bg-slate-50 rounded-lg text-xs font-semibold shadow-xs transition-colors"
                  >
                    Contactar
                  </button>
                  <button
                    onClick={() => setActiveTab('reassign')}
                    className="px-3 py-1.5 bg-white text-slate-900 border border-slate-200 hover:bg-slate-50 rounded-lg text-xs font-semibold shadow-xs transition-colors"
                  >
                    Reasignar
                  </button>
                  <button
                    onClick={() => setActiveTab('resolve')}
                    className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-xs font-semibold shadow-xs transition-colors"
                  >
                    Cerrar Caso
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* TAB 2: CONTACT & LOG COMMUNICATION */}
          {activeTab === 'contact' && (
            <div className="bg-white p-6 rounded-xl border border-slate-200 shadow-xs flex flex-col gap-4">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Registrar Comunicación de Soporte
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">
                  Documenta formalmente los llamados o mensajes a los participantes para trazabilidad de auditoría.
                </p>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Destinatario
                  </label>
                  <select
                    value={contactRecipient}
                    onChange={(e) => setContactRecipient(e.target.value as any)}
                    className="w-full bg-slate-50 border border-slate-200 rounded-lg px-3 py-2 text-xs font-medium text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500"
                  >
                    <option value="cliente">Cliente: {order.customer.name}</option>
                    <option value="repartidor">Repartidor: {order.courier?.name || 'Asignado'}</option>
                    <option value="comercio">Comercio: {order.merchant.name}</option>
                  </select>
                </div>

                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Canal Utilizado
                  </label>
                  <select
                    value={contactChannel}
                    onChange={(e) => setContactChannel(e.target.value as any)}
                    className="w-full bg-slate-50 border border-slate-200 rounded-lg px-3 py-2 text-xs font-medium text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500"
                  >
                    <option value="llamada">Llamada Telefónica</option>
                    <option value="whatsapp">WhatsApp Soporte</option>
                    <option value="push">Notificación Push a App</option>
                    <option value="correo">Correo Electrónico</option>
                  </select>
                </div>
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">
                  Resumen de la Conversación y Acuerdos *
                </label>
                <textarea
                  value={contactNotes}
                  onChange={(e) => setContactNotes(e.target.value)}
                  placeholder="Ej: Se informó retraso de 15m por corte vial. Cliente aceptó esperar y acordó ingreso por portón B con conserjería..."
                  rows={4}
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-3 text-xs text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-amber-500"
                />
              </div>

              <div className="flex items-center justify-between pt-2 border-t border-slate-100">
                <span className="text-[11px] text-slate-400 flex items-center gap-1">
                  <Lock className="w-3.5 h-3.5" />
                  Quedará firmado con su ID de agente ({userRole.toUpperCase()})
                </span>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => setActiveTab('understand')}
                    className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
                  >
                    Cancelar
                  </button>
                  <button
                    onClick={handleRecordCommunication}
                    className="px-4 py-2 bg-amber-600 hover:bg-amber-700 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                  >
                    <Send className="w-3.5 h-3.5" />
                    <span>Guardar Registro en Bitácora</span>
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* TAB 3: REASSIGN COURIER */}
          {activeTab === 'reassign' && (
            <div className="bg-white p-6 rounded-xl border border-slate-200 shadow-xs flex flex-col gap-4">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Reasignación Asistida de Repartidor
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">
                  Selecciona un repartidor disponible en radio inmediato de Providencia / Santiago para transferir la comanda.
                </p>
              </div>

              <div className="flex flex-col gap-2">
                <label className="text-xs font-semibold text-slate-700">
                  Repartidores Cercanos en Línea (Con disponibilidad inmediata):
                </label>
                <div className="flex flex-col gap-2">
                  {nearbyCouriers.map((courier) => (
                    <label
                      key={courier.id}
                      className={`flex items-center justify-between p-3 rounded-lg border cursor-pointer transition-all ${
                        selectedCourierId === courier.id
                          ? 'border-purple-500 bg-purple-50/50'
                          : 'border-slate-200 hover:bg-slate-50'
                      }`}
                    >
                      <div className="flex items-center gap-3">
                        <input
                          type="radio"
                          name="courier"
                          value={courier.id}
                          checked={selectedCourierId === courier.id}
                          onChange={() => setSelectedCourierId(courier.id)}
                          className="accent-purple-600"
                        />
                        <div>
                          <span className="font-semibold text-xs text-slate-900">
                            {courier.name}
                          </span>
                          <span className="text-[11px] text-slate-500 block">
                            {courier.vehicle} · Zona {courier.zone} · ★ {courier.rating}
                          </span>
                        </div>
                      </div>
                      <span className="text-xs font-semibold font-mono text-purple-700 bg-purple-100 px-2 py-0.5 rounded">
                        Llegada en ~{courier.etaMin} min
                      </span>
                    </label>
                  ))}
                </div>
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">
                  Motivo de Reasignación (Requerido para auditoría) *
                </label>
                <input
                  type="text"
                  value={reassignReason}
                  onChange={(e) => setReassignReason(e.target.value)}
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-purple-500"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
                <button
                  onClick={() => setActiveTab('understand')}
                  className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
                >
                  Cancelar
                </button>
                <button
                  onClick={handleReassignCourier}
                  className="px-4 py-2 bg-purple-600 hover:bg-purple-700 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                >
                  <UserCheck className="w-3.5 h-3.5" />
                  <span>Confirmar Reasignación Inmediata</span>
                </button>
              </div>
            </div>
          )}

          {/* TAB 4: NOTIFY DELAY TO CUSTOMER */}
          {activeTab === 'notify_delay' && (
            <div className="bg-white p-6 rounded-xl border border-slate-200 shadow-xs flex flex-col gap-4">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Notificar Ajuste de ETA al Cliente
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">
                  Actualiza la hora estimada en la app del cliente para reducir la fricción y llamadas reiteradas.
                </p>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Tiempo Adicional Estimado (Minutos)
                  </label>
                  <div className="flex items-center gap-2">
                    {[10, 15, 20, 30].map((min) => (
                      <button
                        key={min}
                        onClick={() => setAdditionalMinutes(min)}
                        className={`px-3 py-1.5 rounded-lg text-xs font-semibold border transition-all ${
                          additionalMinutes === min
                            ? 'bg-amber-600 text-white border-amber-600 shadow-xs'
                            : 'bg-slate-50 text-slate-700 border-slate-200 hover:bg-slate-100'
                        }`}
                      >
                        +{min} min
                      </button>
                    ))}
                  </div>
                </div>

                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Nuevo ETA Calculado
                  </label>
                  <span className="font-mono text-base font-bold text-slate-900 bg-slate-100 px-3 py-1.5 rounded-lg block w-max">
                    14:45 CLT
                  </span>
                </div>
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">
                  Mensaje Push / SMS para el Cliente *
                </label>
                <textarea
                  value={delayCustomerMessage}
                  onChange={(e) => setDelayCustomerMessage(e.target.value)}
                  rows={3}
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-3 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
                <button
                  onClick={() => setActiveTab('understand')}
                  className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
                >
                  Cancelar
                </button>
                <button
                  onClick={handleNotifyDelay}
                  className="px-4 py-2 bg-amber-600 hover:bg-amber-700 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                >
                  <Send className="w-3.5 h-3.5" />
                  <span>Enviar Notificación Oficial</span>
                </button>
              </div>
            </div>
          )}

          {/* TAB 5: RESOLVE & CLOSE INCIDENT */}
          {activeTab === 'resolve' && (
            <div className="bg-white p-6 rounded-xl border border-slate-200 shadow-xs flex flex-col gap-4">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Cerrar Caso con Resolución y Asentar en Auditoría
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">
                  Formaliza la solución entregada. El caso cambiará a estado nominal y se generará hash de verificación.
                </p>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Código de Cierre Logístico
                  </label>
                  <select
                    value={resolutionCode}
                    onChange={(e) => setResolutionCode(e.target.value)}
                    className="w-full bg-slate-50 border border-slate-200 rounded-lg px-3 py-2 text-xs font-medium text-slate-900 focus:outline-none focus:ring-1 focus:ring-emerald-500"
                  >
                    <option value="LOG-RES-941A">LOG-RES-941A · Contingencia vial asistida con desvío</option>
                    <option value="LOG-RES-REASIG">LOG-RES-REASIG · Reasignado exitosamente a nuevo chofer</option>
                    <option value="LOG-RES-CLIENTE">LOG-RES-CLIENTE · Contacto telefónico acordado con cliente</option>
                    <option value="LOG-RES-COMP">LOG-RES-COMP · Compensación formal de tiempo otorgada</option>
                  </select>
                </div>

                <div>
                  <label className="text-xs font-semibold text-slate-700 block mb-1">
                    Canal en que se comunicó la solución
                  </label>
                  <select
                    value={informedChannel}
                    onChange={(e) => setInformedChannel(e.target.value)}
                    className="w-full bg-slate-50 border border-slate-200 rounded-lg px-3 py-2 text-xs font-medium text-slate-900 focus:outline-none focus:ring-1 focus:ring-emerald-500"
                  >
                    <option value="Llamada Telefónica">Llamada Telefónica</option>
                    <option value="WhatsApp Soporte">WhatsApp Soporte</option>
                    <option value="Notificación App Repartidor">Notificación App Repartidor</option>
                    <option value="Conserjería Presencial">Conserjería Presencial</option>
                  </select>
                </div>
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">
                  Descripción Detallada de la Solución Aplicada *
                </label>
                <textarea
                  value={solutionSummary}
                  onChange={(e) => setSolutionSummary(e.target.value)}
                  rows={3}
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-3 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-emerald-500"
                />
              </div>

              <div className="flex items-center justify-between pt-2 border-t border-slate-100">
                <span className="text-[11px] text-slate-400">
                  Operador responsable: Valentina Morales (ADMIN-ID #001)
                </span>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => setActiveTab('understand')}
                    className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
                  >
                    Cancelar
                  </button>
                  <button
                    onClick={handleResolveIncident}
                    className="px-4 py-2 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                  >
                    <CheckCircle className="w-3.5 h-3.5" />
                    <span>Cerrar Incidente Formalmente</span>
                  </button>
                </div>
              </div>
            </div>
          )}

          {/* TAB 6: REOPEN CASE WITH MANDATORY REASON */}
          {activeTab === 'reopen' && (
            <div className="bg-white p-6 rounded-xl border border-red-200 shadow-xs flex flex-col gap-4">
              <div className="flex items-center gap-2 text-red-900 font-semibold text-sm">
                <RotateCcw className="w-4 h-4 text-red-600" />
                <span>Reapertura de Caso Justificada</span>
              </div>
              <p className="text-xs text-slate-600">
                Según las directrices de gobernanza de FlashDrop, la reapertura de un caso cerrado exige fundamentar el motivo y registrar al operador responsable.
              </p>

              <div>
                <label className="text-xs font-semibold text-slate-900 block mb-1">
                  Motivo Obligatorio de Reapertura *
                </label>
                <textarea
                  value={reopenReason}
                  onChange={(e) => setReopenReason(e.target.value)}
                  placeholder="Ej: Cliente reporta tras entrega asistida que empaque llegó con derrame o faltan salsas adicionales..."
                  rows={3}
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-3 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-red-500"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
                <button
                  onClick={() => setActiveTab('understand')}
                  className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
                >
                  Cancelar
                </button>
                <button
                  onClick={handleReopenIncident}
                  className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                >
                  <RotateCcw className="w-3.5 h-3.5" />
                  <span>Confirmar Reapertura Justificada</span>
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
