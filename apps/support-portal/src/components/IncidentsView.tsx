import React, { useState } from 'react';
import { Incident, UserRole } from '../types';
import {
  AlertOctagon,
  CheckCircle,
  Clock,
  Phone,
  MessageSquare,
  FileText,
  RotateCcw,
  Shield,
  Search,
  ExternalLink,
  ChevronRight,
  Send,
  Lock,
} from 'lucide-react';

interface IncidentsViewProps {
  incidents: Incident[];
  userRole: UserRole;
  onUpdateIncident: (incident: Incident) => void;
  onAddAuditLog: (action: string, entity: string, reason: string) => void;
  onShowToast: (title: string, message: string, type: 'success' | 'warning' | 'info') => void;
}

export const IncidentsView: React.FC<IncidentsViewProps> = ({
  incidents,
  userRole,
  onUpdateIncident,
  onAddAuditLog,
  onShowToast,
}) => {
  const [selectedIncidentId, setSelectedIncidentId] = useState(incidents[0]?.id || '#INC-402');
  const [filterStatus, setFilterStatus] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');

  // Resolution modal state
  const [isResolving, setIsResolving] = useState(false);
  const [resolutionCode, setResolutionCode] = useState('LOG-RES-941A');
  const [resolutionNotes, setResolutionNotes] = useState('');
  const [resolutionChannel, setResolutionChannel] = useState('Llamada Telefónica');

  // Reopen modal state
  const [isReopening, setIsReopening] = useState(false);
  const [reopenReason, setReopenReason] = useState('');

  // Quick Communication form state
  const [commRecipient, setCommRecipient] = useState<'cliente' | 'repartidor' | 'comercio'>('cliente');
  const [commChannel, setCommChannel] = useState<'llamada' | 'whatsapp' | 'push' | 'correo'>('llamada');
  const [commSummary, setCommSummary] = useState('');

  const selectedIncident = incidents.find((i) => i.id === selectedIncidentId) || incidents[0];

  const filtered = incidents.filter((inc) => {
    if (filterStatus !== 'all' && inc.status !== filterStatus) return false;
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      return (
        inc.id.toLowerCase().includes(q) ||
        inc.orderId.toLowerCase().includes(q) ||
        inc.title.toLowerCase().includes(q) ||
        inc.responsibleAgent.toLowerCase().includes(q)
      );
    }
    return true;
  });

  const handleAddCommunication = () => {
    if (!commSummary.trim() || !selectedIncident) return;

    const newComm = {
      id: `COMM-${Date.now()}`,
      timestamp: `${new Date().toTimeString().substring(0, 5)} CLT`,
      recipientType: commRecipient,
      recipientName: commRecipient === 'cliente' ? 'Cliente Final' : commRecipient === 'repartidor' ? 'Repartidor en Ruta' : 'Comercio Aliado',
      channel: commChannel,
      summary: commSummary,
      agent: 'Valentina Morales',
    };

    const updated = {
      ...selectedIncident,
      communications: [...selectedIncident.communications, newComm],
      updatedAt: `${new Date().toTimeString().substring(0, 5)} CLT`,
    };

    onUpdateIncident(updated);
    onAddAuditLog(
      `Registro Comunicación (${commChannel})`,
      `${selectedIncident.id} · ${newComm.recipientName}`,
      commSummary
    );
    onShowToast('Comunicación Registrada', 'El evento ha sido registrado en la cadena de auditoría.', 'success');
    setCommSummary('');
  };

  const handleResolve = () => {
    if (!resolutionNotes.trim()) {
      alert('Por favor ingrese el resumen de la solución aplicada.');
      return;
    }

    const updated: Incident = {
      ...selectedIncident,
      status: 'resuelto',
      resolution: {
        resolvedAt: `${new Date().toTimeString().substring(0, 5)} CLT`,
        code: resolutionCode,
        solutionSummary: resolutionNotes,
        informedChannel: resolutionChannel,
        agent: 'Valentina Morales',
      },
    };

    onUpdateIncident(updated);
    onAddAuditLog(
      `Resolución de Incidente (${resolutionCode})`,
      selectedIncident.id,
      resolutionNotes
    );
    onShowToast('Incidente Resuelto', `Caso ${selectedIncident.id} resuelto y cerrado exitosamente.`, 'success');
    setIsResolving(false);
    setResolutionNotes('');
  };

  const handleReopen = () => {
    if (!reopenReason.trim()) {
      alert('Debe ingresar un motivo obligatorio de reapertura.');
      return;
    }

    const updated: Incident = {
      ...selectedIncident,
      status: 'en_atencion',
      reopenHistory: [
        ...(selectedIncident.reopenHistory || []),
        {
          reopenedAt: `${new Date().toTimeString().substring(0, 5)} CLT`,
          reason: reopenReason,
          agent: 'Valentina Morales',
        },
      ],
    };

    onUpdateIncident(updated);
    onAddAuditLog(
      'Reapertura de Incidente',
      selectedIncident.id,
      reopenReason
    );
    onShowToast('Incidente Reabierto', `Caso ${selectedIncident.id} reabierto con justificación documentada.`, 'warning');
    setIsReopening(false);
    setReopenReason('');
  };

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-amber-700 uppercase tracking-wider mb-1">
            <AlertOctagon className="w-4 h-4 text-amber-600" />
            <span>Módulo de Soporte y Contingencias</span>
          </div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Gestión Operativa de Incidentes
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Registro, priorización, seguimiento y cierre de casos con evidencia y trazabilidad legal.
          </p>
        </div>

        {/* Filters */}
        <div className="flex items-center gap-2">
          <div className="relative min-w-[200px]">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Buscar #INC, pedido..."
              className="w-full bg-white border border-slate-200 rounded-lg pl-9 pr-3 py-1.5 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500 shadow-xs"
            />
          </div>

          <select
            value={filterStatus}
            onChange={(e) => setFilterStatus(e.target.value)}
            className="bg-white border border-slate-200 rounded-lg px-3 py-1.5 text-xs font-medium text-slate-800 shadow-xs focus:outline-none focus:ring-1 focus:ring-amber-500 cursor-pointer"
          >
            <option value="all">Todos los estados</option>
            <option value="abierto">Abierto</option>
            <option value="en_atencion">En atención</option>
            <option value="resuelto">Resuelto</option>
          </select>
        </div>
      </div>

      {/* Grid: Left = Incident Queue (4 cols) / Right = Case Detail & Action (8 cols) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left: Incident List */}
        <div className="lg:col-span-4 flex flex-col gap-2.5">
          <span className="text-xs font-bold text-slate-700 px-1">
            Cola de Incidentes ({filtered.length})
          </span>

          {filtered.map((inc) => {
            const isSelected = inc.id === selectedIncidentId;
            return (
              <div
                key={inc.id}
                onClick={() => setSelectedIncidentId(inc.id)}
                className={`bg-white rounded-xl border p-3.5 transition-all cursor-pointer relative overflow-hidden ${
                  isSelected
                    ? 'border-amber-500 ring-2 ring-amber-500/20 shadow-sm'
                    : 'border-slate-200 hover:border-slate-300 shadow-xs'
                }`}
              >
                {/* Criticality dot */}
                <div
                  className={`absolute left-0 top-3 bottom-3 w-1.5 rounded-r ${
                    inc.priority === 'alta'
                      ? 'bg-red-600'
                      : inc.priority === 'media'
                      ? 'bg-amber-500'
                      : 'bg-blue-500'
                  }`}
                ></div>

                <div className="pl-2 flex flex-col gap-1.5">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-1.5">
                      <span className="font-mono text-xs font-bold text-slate-900">
                        {inc.id}
                      </span>
                      <span
                        className={`text-[10px] font-semibold px-2 py-0.2 rounded-full border ${
                          inc.priority === 'alta'
                            ? 'bg-red-50 text-red-700 border-red-200'
                            : 'bg-amber-50 text-amber-800 border-amber-200'
                        }`}
                      >
                        Prioridad {inc.priority.toUpperCase()}
                      </span>
                    </div>
                    <span className="text-[11px] text-slate-400 font-mono">
                      {inc.createdAt}
                    </span>
                  </div>

                  <span className="text-xs font-semibold text-slate-900 line-clamp-1">
                    {inc.title}
                  </span>

                  <div className="flex items-center justify-between text-[11px] text-slate-500 pt-1 border-t border-slate-100">
                    <span className="font-mono">Pedido {inc.orderId}</span>
                    <span
                      className={`font-semibold capitalize ${
                        inc.status === 'resuelto'
                          ? 'text-emerald-700'
                          : inc.status === 'en_atencion'
                          ? 'text-amber-700'
                          : 'text-red-700'
                      }`}
                    >
                      {inc.status.replace('_', ' ')}
                    </span>
                  </div>
                </div>
              </div>
            );
          })}
        </div>

        {/* Right: Selected Incident Detail */}
        {selectedIncident && (
          <div className="lg:col-span-8 flex flex-col gap-5">
            {/* Incident Header Card */}
            <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-3">
              <div className="flex items-start justify-between gap-3 flex-wrap">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-mono text-lg font-bold text-slate-900">
                      {selectedIncident.id}
                    </span>
                    <span
                      className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${
                        selectedIncident.status === 'resuelto'
                          ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                          : selectedIncident.status === 'en_atencion'
                          ? 'bg-amber-50 text-amber-800 border-amber-200'
                          : 'bg-red-50 text-red-800 border-red-200'
                      }`}
                    >
                      Estado: {selectedIncident.status.replace('_', ' ').toUpperCase()}
                    </span>
                    <span className="text-xs font-mono text-slate-500">
                      Vía {selectedIncident.originChannel.replace('_', ' ')}
                    </span>
                  </div>
                  <h2 className="text-base font-bold text-slate-900 mt-1">
                    {selectedIncident.title}
                  </h2>
                  <span className="text-xs text-slate-500">
                    Asociado a Pedido en Despacho: <strong className="text-slate-900 font-mono">{selectedIncident.orderId}</strong> · Responsable: <strong className="text-slate-900">{selectedIncident.responsibleAgent}</strong>
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  {selectedIncident.status !== 'resuelto' ? (
                    <button
                      onClick={() => setIsResolving(true)}
                      className="px-3.5 py-1.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-xs font-bold shadow-xs flex items-center gap-1.5 transition-colors"
                    >
                      <CheckCircle className="w-3.5 h-3.5" />
                      <span>Cerrar con Resolución</span>
                    </button>
                  ) : (
                    <button
                      onClick={() => setIsReopening(true)}
                      className="px-3.5 py-1.5 bg-red-600 hover:bg-red-700 text-white rounded-lg text-xs font-bold shadow-xs flex items-center gap-1.5 transition-colors"
                    >
                      <RotateCcw className="w-3.5 h-3.5" />
                      <span>Reabrir Caso Justificado</span>
                    </button>
                  )}
                </div>
              </div>

              {/* Description & Support Internal Notes */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-2">
                <div className="bg-slate-50 p-3 rounded-lg border border-slate-200 text-xs">
                  <span className="font-semibold text-slate-700 block mb-1 uppercase tracking-wider text-[10px]">
                    Descripción del Caso
                  </span>
                  <p className="text-slate-800 leading-relaxed">
                    {selectedIncident.description}
                  </p>
                </div>

                <div className="bg-amber-50/60 p-3 rounded-lg border border-amber-200 text-xs">
                  <span className="font-semibold text-amber-900 block mb-1 uppercase tracking-wider text-[10px]">
                    Nota Interna de Soporte
                  </span>
                  <p className="text-slate-800 leading-relaxed">
                    {selectedIncident.supportNotes}
                  </p>
                </div>
              </div>

              {/* Resolution details if already resolved */}
              {selectedIncident.resolution && (
                <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-lg text-xs flex flex-col gap-1">
                  <div className="flex items-center justify-between text-emerald-900 font-bold">
                    <span>Resolución Formal ({selectedIncident.resolution.code})</span>
                    <span className="font-mono text-[11px]">Resuelto: {selectedIncident.resolution.resolvedAt}</span>
                  </div>
                  <p className="text-slate-800">{selectedIncident.resolution.solutionSummary}</p>
                  <span className="text-slate-500 text-[11px]">
                    Informado vía: {selectedIncident.resolution.informedChannel} · Agente: {selectedIncident.resolution.agent}
                  </span>
                </div>
              )}
            </div>

            {/* Photographic Evidence & Telemetry */}
            {selectedIncident.evidenceUrl && (
              <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-3">
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <FileText className="w-4 h-4 text-amber-600" />
                    <span className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                      Evidencia Fotográfica Adjunta
                    </span>
                  </div>
                  <span className="text-xs text-slate-500 font-mono">
                    {selectedIncident.evidenceMetadata}
                  </span>
                </div>

                <div className="relative rounded-lg overflow-hidden border border-slate-200 max-h-56">
                  <img
                    src={selectedIncident.evidenceUrl}
                    alt="Evidencia fotográfica de desvío u obras en vía pública"
                    className="w-full h-56 object-cover"
                  />
                  <div className="absolute bottom-2 left-2 px-2.5 py-1 rounded bg-slate-900/80 backdrop-blur-xs text-white text-[11px] font-mono">
                    Subido desde App Repartidor · Geolocalización confirmada en terreno
                  </div>
                </div>
              </div>
            )}

            {/* Communications Logger */}
            <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                    Registro de Comunicaciones Realizadas
                  </h3>
                  <span className="text-[11px] text-slate-400">
                    Registro formal de auditoría para trazabilidad del caso
                  </span>
                </div>
                <span className="font-mono text-xs text-slate-500">
                  {selectedIncident.communications.length} registros
                </span>
              </div>

              {/* Communication Entries List */}
              <div className="flex flex-col gap-2.5">
                {selectedIncident.communications.map((comm) => (
                  <div
                    key={comm.id}
                    className="p-3 bg-slate-50 rounded-lg border border-slate-200 text-xs flex flex-col gap-1"
                  >
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-2">
                        <span className="font-bold text-slate-900 capitalize">
                          {comm.recipientType}: {comm.recipientName}
                        </span>
                        <span className="text-[10px] font-semibold px-2 py-0.2 rounded bg-slate-200 text-slate-700 uppercase">
                          {comm.channel}
                        </span>
                      </div>
                      <span className="font-mono text-[11px] text-slate-400">
                        {comm.timestamp} · {comm.agent}
                      </span>
                    </div>
                    <p className="text-slate-700 leading-normal">{comm.summary}</p>
                  </div>
                ))}
              </div>

              {/* Add Communication Inline Form */}
              <div className="pt-3 border-t border-slate-100 flex flex-col gap-2.5">
                <span className="text-xs font-semibold text-slate-800">
                  Agregar Nueva Comunicación al Caso
                </span>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <select
                    value={commRecipient}
                    onChange={(e) => setCommRecipient(e.target.value as any)}
                    className="bg-slate-50 border border-slate-200 rounded-md p-2 text-xs font-medium text-slate-900 focus:outline-none"
                  >
                    <option value="cliente">Destinatario: Cliente</option>
                    <option value="repartidor">Destinatario: Repartidor</option>
                    <option value="comercio">Destinatario: Comercio</option>
                  </select>

                  <select
                    value={commChannel}
                    onChange={(e) => setCommChannel(e.target.value as any)}
                    className="bg-slate-50 border border-slate-200 rounded-md p-2 text-xs font-medium text-slate-900 focus:outline-none"
                  >
                    <option value="llamada">Canal: Llamada Telefónica</option>
                    <option value="whatsapp">Canal: WhatsApp</option>
                    <option value="push">Canal: Push App</option>
                    <option value="correo">Canal: Correo</option>
                  </select>
                </div>

                <div className="flex gap-2">
                  <input
                    type="text"
                    value={commSummary}
                    onChange={(e) => setCommSummary(e.target.value)}
                    placeholder="Escriba lo conversado o acordado..."
                    className="flex-1 bg-slate-50 border border-slate-200 rounded-md px-3 py-2 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500"
                  />
                  <button
                    onClick={handleAddCommunication}
                    className="px-3.5 py-2 bg-amber-600 hover:bg-amber-700 text-white rounded-md text-xs font-semibold shadow-xs flex items-center gap-1 shrink-0"
                  >
                    <Send className="w-3.5 h-3.5" />
                    <span>Registrar</span>
                  </button>
                </div>
              </div>
            </div>

            {/* Cryptographic Verification Hash (Proposal requirement) */}
            <div className="p-3 bg-slate-50 border border-slate-200 rounded-lg flex items-center justify-between text-xs">
              <div className="flex items-center gap-2 text-slate-600">
                <Shield className="w-4 h-4 text-slate-400" />
                <span>Hash Criptográfico de Auditoría SHA-256:</span>
              </div>
              <span className="font-mono text-slate-800 font-semibold bg-white px-2 py-0.5 rounded border border-slate-200">
                {selectedIncident.hashSha256}
              </span>
            </div>
          </div>
        )}
      </div>

      {/* MODAL: CERRAR INCIDENTE CON RESOLUCION */}
      {isResolving && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-xs">
          <div className="bg-white rounded-xl shadow-xl w-full max-w-lg p-5 flex flex-col gap-4 border border-slate-200">
            <div>
              <h3 className="text-base font-bold text-slate-900">
                Cerrar Caso {selectedIncident.id} con Resolución
              </h3>
              <p className="text-xs text-slate-500 mt-0.5">
                Ingresa los datos finales de cierre para la auditoría formal.
              </p>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-700 block mb-1">
                Código de Cierre
              </label>
              <select
                value={resolutionCode}
                onChange={(e) => setResolutionCode(e.target.value)}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2 text-xs font-medium text-slate-900"
              >
                <option value="LOG-RES-941A">LOG-RES-941A · Contingencia vial asistida con desvío</option>
                <option value="LOG-RES-REASIG">LOG-RES-REASIG · Reasignación de chofer efectuada</option>
                <option value="LOG-RES-COMP">LOG-RES-COMP · Compensación de tiempo aplicada</option>
              </select>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-700 block mb-1">
                Canal en que se comunicó al afectado
              </label>
              <select
                value={resolutionChannel}
                onChange={(e) => setResolutionChannel(e.target.value)}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2 text-xs font-medium text-slate-900"
              >
                <option value="Llamada Telefónica">Llamada Telefónica</option>
                <option value="WhatsApp Soporte">WhatsApp Soporte</option>
                <option value="Push App">Push App</option>
              </select>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-700 block mb-1">
                Resumen de la Solución Aplicada *
              </label>
              <textarea
                value={resolutionNotes}
                onChange={(e) => setResolutionNotes(e.target.value)}
                placeholder="Detalla cómo se resolvió la situación..."
                rows={3}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900 focus:outline-none"
              />
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
              <button
                onClick={() => setIsResolving(false)}
                className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
              >
                Cancelar
              </button>
              <button
                onClick={handleResolve}
                className="px-4 py-2 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-xs font-bold shadow-xs"
              >
                Confirmar y Cerrar
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL: REAPERTURA DE CASO JUSTIFICADA */}
      {isReopening && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-xs">
          <div className="bg-white rounded-xl shadow-xl w-full max-w-lg p-5 flex flex-col gap-4 border border-red-200">
            <div>
              <h3 className="text-base font-bold text-red-950">
                Reabrir Caso {selectedIncident.id} con Justificación
              </h3>
              <p className="text-xs text-slate-600 mt-0.5">
                Debe registrar el motivo obligatorio que fundamenta la reapertura del caso cerrado.
              </p>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-900 block mb-1">
                Motivo Justificado de Reapertura *
              </label>
              <textarea
                value={reopenReason}
                onChange={(e) => setReopenReason(e.target.value)}
                placeholder="Ej: Cliente reporta tras entrega que comanda llegó con derrame o falta de producto..."
                rows={3}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900 focus:outline-none"
              />
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
              <button
                onClick={() => setIsReopening(false)}
                className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
              >
                Cancelar
              </button>
              <button
                onClick={handleReopen}
                className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-xs font-bold shadow-xs"
              >
                Confirmar Reapertura
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
