import React, { useState } from 'react';
import { Participant, UserRole } from '../types';
import {
  Users,
  Store,
  Bike,
  Shield,
  CheckCircle,
  Clock,
  AlertTriangle,
  Ban,
  Search,
  FileCheck,
  Building,
  KeyRound,
  ExternalLink,
} from 'lucide-react';

interface ParticipantsViewProps {
  participants: Participant[];
  userRole: UserRole;
  onUpdateParticipant: (participant: Participant) => void;
  onAddAuditLog: (action: string, entity: string, reason: string) => void;
  onShowToast: (title: string, message: string, type: 'success' | 'warning' | 'info') => void;
}

export const ParticipantsView: React.FC<ParticipantsViewProps> = ({
  participants,
  userRole,
  onUpdateParticipant,
  onAddAuditLog,
  onShowToast,
}) => {
  const [selectedType, setSelectedType] = useState<'all' | 'comercio' | 'repartidor'>('all');
  const [statusFilter, setStatusFilter] = useState<'all' | 'activo' | 'en_revision' | 'suspendido'>('all');
  const [searchQuery, setSearchQuery] = useState('');

  // Suspend modal state
  const [isSuspending, setIsSuspending] = useState(false);
  const [targetParticipant, setTargetParticipant] = useState<Participant | null>(null);
  const [suspensionReason, setSuspensionReason] = useState('');

  // Inspection drawer state
  const [inspectingParticipant, setInspectingParticipant] = useState<Participant | null>(participants[0]);

  const filtered = participants.filter((p) => {
    if (selectedType !== 'all' && p.type !== selectedType) return false;
    if (statusFilter !== 'all' && p.status !== statusFilter) return false;
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      return (
        p.name.toLowerCase().includes(q) ||
        p.rut.toLowerCase().includes(q) ||
        p.zone.toLowerCase().includes(q)
      );
    }
    return true;
  });

  const handleApproveKyc = (participant: Participant) => {
    if (userRole === 'analisis') {
      alert('El perfil Análisis del Negocio tiene permisos de solo lectura.');
      return;
    }

    const updated: Participant = {
      ...participant,
      status: 'activo',
      criticality: 'nominal',
      documents: participant.documents.map((d) => ({ ...d, status: 'validado' })),
    };

    onUpdateParticipant(updated);
    onAddAuditLog(
      'Alta / Activación Aprobada',
      `${participant.type === 'comercio' ? 'Comercio' : 'Repartidor'}: ${participant.name}`,
      'Documentación completa validada según normativa chilena.'
    );
    onShowToast(
      'Participante Activado',
      `${participant.name} ha sido habilitado para operar en Santiago RM.`,
      'success'
    );
  };

  const handleOpenSuspendModal = (participant: Participant) => {
    if (userRole === 'analisis') {
      alert('El perfil Análisis del Negocio tiene permisos de solo lectura.');
      return;
    }
    if (userRole === 'soporte') {
      alert('Soporte Operativo recopila antecedentes. La suspensión formal requiere autorización del Responsable de Administración.');
      return;
    }
    setTargetParticipant(participant);
    setSuspensionReason('');
    setIsSuspending(true);
  };

  const handleConfirmSuspend = () => {
    if (!targetParticipant) return;
    if (!suspensionReason.trim()) {
      alert('Debe ingresar un motivo obligatorio para asentar la suspensión en la auditoría inmutable.');
      return;
    }

    const updated: Participant = {
      ...targetParticipant,
      status: 'suspendido',
      criticality: 'critical',
      suspensionReason: suspensionReason,
    };

    onUpdateParticipant(updated);
    onAddAuditLog(
      'Suspensión de Cuenta',
      `${targetParticipant.type === 'comercio' ? 'Comercio' : 'Repartidor'}: ${targetParticipant.name}`,
      suspensionReason
    );
    onShowToast(
      'Cuenta Suspendida',
      `${targetParticipant.name} fue suspendido temporalmente. Desconectado de la red RM.`,
      'warning'
    );
    setIsSuspending(false);
  };

  const handleReactivate = (participant: Participant) => {
    if (userRole !== 'admin') {
      alert('Solo el Responsable de Administración puede reactivar cuentas suspendidas.');
      return;
    }

    const updated: Participant = {
      ...participant,
      status: 'activo',
      criticality: 'nominal',
      suspensionReason: undefined,
    };

    onUpdateParticipant(updated);
    onAddAuditLog(
      'Reactivación de Cuenta',
      `${participant.name}`,
      'Regularización de antecedentes verificada.'
    );
    onShowToast(
      'Cuenta Reactivada',
      `${participant.name} habilitado nuevamente para despachos.`,
      'success'
    );
  };

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-amber-700 uppercase tracking-wider mb-1">
            <Users className="w-4 h-4 text-amber-600" />
            <span>Directorio de Comercios y Repartidores RM</span>
          </div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Gestión de Participantes y Validación KYC
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Supervisión documental, cumplimiento sanitario y suspensiones con motivo obligatorio registrado.
          </p>
        </div>

        {/* Search */}
        <div className="relative min-w-[220px]">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Buscar por Nombre, RUT o Comuna..."
            className="w-full bg-white border border-slate-200 rounded-lg pl-9 pr-3 py-1.5 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-amber-500 shadow-xs"
          />
        </div>
      </div>

      {/* Filter Tabs Toolbar */}
      <div className="bg-white rounded-xl border border-slate-200 p-3.5 shadow-xs flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-1.5 p-1 bg-slate-100 rounded-lg border border-slate-200/80">
          <button
            onClick={() => setSelectedType('all')}
            className={`px-3 py-1 text-xs font-semibold rounded-md transition-all ${
              selectedType === 'all'
                ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Todos
          </button>
          <button
            onClick={() => setSelectedType('comercio')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs font-semibold rounded-md transition-all ${
              selectedType === 'comercio'
                ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Store className="w-3.5 h-3.5 text-amber-600" />
            <span>Comercios</span>
          </button>
          <button
            onClick={() => setSelectedType('repartidor')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs font-semibold rounded-md transition-all ${
              selectedType === 'repartidor'
                ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Bike className="w-3.5 h-3.5 text-blue-600" />
            <span>Repartidores</span>
          </button>
        </div>

        {/* Status subfilters */}
        <div className="flex items-center gap-1.5 text-xs">
          <button
            onClick={() => setStatusFilter('en_revision')}
            className={`px-2.5 py-1 rounded-md font-semibold transition-all ${
              statusFilter === 'en_revision'
                ? 'bg-amber-100 text-amber-900 border border-amber-300'
                : 'bg-slate-50 text-slate-600 hover:bg-slate-100'
            }`}
          >
            Pendientes KYC (2)
          </button>
          <button
            onClick={() => setStatusFilter('activo')}
            className={`px-2.5 py-1 rounded-md font-semibold transition-all ${
              statusFilter === 'activo'
                ? 'bg-emerald-100 text-emerald-900 border border-emerald-300'
                : 'bg-slate-50 text-slate-600 hover:bg-slate-100'
            }`}
          >
            Activos
          </button>
          <button
            onClick={() => setStatusFilter('suspendido')}
            className={`px-2.5 py-1 rounded-md font-semibold transition-all ${
              statusFilter === 'suspendido'
                ? 'bg-red-100 text-red-900 border border-red-300'
                : 'bg-slate-50 text-slate-600 hover:bg-slate-100'
            }`}
          >
            Suspendidos
          </button>
          <button
            onClick={() => setStatusFilter('all')}
            className={`px-2.5 py-1 rounded-md font-semibold transition-all ${
              statusFilter === 'all'
                ? 'bg-slate-800 text-white'
                : 'bg-slate-50 text-slate-600 hover:bg-slate-100'
            }`}
          >
            Ver Todos
          </button>
        </div>
      </div>

      {/* Split: Left = Participants Cards / Right = Deep Inspector */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-5 items-start">
        {/* Left Column: Cards List */}
        <div className="xl:col-span-8 flex flex-col gap-3">
          {filtered.map((participant) => {
            const isSelected = inspectingParticipant?.id === participant.id;
            return (
              <div
                key={participant.id}
                onClick={() => setInspectingParticipant(participant)}
                className={`bg-white rounded-xl border p-4 shadow-xs flex flex-col gap-3 cursor-pointer transition-all ${
                  isSelected
                    ? 'border-amber-500 ring-2 ring-amber-500/20'
                    : 'border-slate-200 hover:border-slate-300'
                }`}
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-3">
                    <div
                      className={`w-10 h-10 rounded-lg flex items-center justify-center shrink-0 ${
                        participant.type === 'comercio'
                          ? 'bg-amber-100 text-amber-800'
                          : 'bg-blue-100 text-blue-800'
                      }`}
                    >
                      {participant.type === 'comercio' ? (
                        <Store className="w-5 h-5" />
                      ) : (
                        <Bike className="w-5 h-5" />
                      )}
                    </div>

                    <div className="flex flex-col">
                      <div className="flex items-center gap-2">
                        <span className="font-bold text-sm text-slate-900">
                          {participant.name}
                        </span>
                        <span
                          className={`text-[10px] font-semibold px-2 py-0.2 rounded-full border ${
                            participant.status === 'activo'
                              ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                              : participant.status === 'en_revision'
                              ? 'bg-amber-50 text-amber-800 border-amber-200'
                              : 'bg-red-50 text-red-800 border-red-200'
                          }`}
                        >
                          {participant.status.replace('_', ' ').toUpperCase()}
                        </span>
                      </div>

                      <div className="flex items-center gap-3 text-xs text-slate-500 mt-0.5">
                        <span className="font-mono">RUT: {participant.rut}</span>
                        <span>·</span>
                        <span>Zona: <strong className="text-slate-800">{participant.zone}</strong></span>
                        <span>·</span>
                        <span className="font-mono">{participant.phoneMasked}</span>
                      </div>
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="flex items-center gap-2">
                    {participant.status === 'en_revision' && (
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          handleApproveKyc(participant);
                        }}
                        className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-700 text-white rounded-lg text-xs font-bold shadow-xs flex items-center gap-1"
                      >
                        <CheckCircle className="w-3.5 h-3.5" />
                        <span>Aprobar Alta</span>
                      </button>
                    )}

                    {participant.status === 'activo' && (
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          handleOpenSuspendModal(participant);
                        }}
                        className="px-3 py-1.5 bg-white border border-red-200 hover:bg-red-50 text-red-700 rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1"
                      >
                        <Ban className="w-3.5 h-3.5" />
                        <span>Suspender</span>
                      </button>
                    )}

                    {participant.status === 'suspendido' && (
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          handleReactivate(participant);
                        }}
                        className="px-3 py-1.5 bg-slate-900 hover:bg-slate-800 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1"
                      >
                        <CheckCircle className="w-3.5 h-3.5" />
                        <span>Reactivar</span>
                      </button>
                    )}
                  </div>
                </div>

                {/* Suspension reason banner if suspended */}
                {participant.status === 'suspendido' && participant.suspensionReason && (
                  <div className="p-2.5 bg-red-50 border border-red-200 rounded-lg text-xs text-red-900 flex items-start gap-2">
                    <AlertTriangle className="w-4 h-4 text-red-600 shrink-0 mt-0.5" />
                    <div>
                      <strong>Motivo de Suspensión Registrado: </strong>
                      <span>{participant.suspensionReason}</span>
                    </div>
                  </div>
                )}

                {/* Document Status Checkchips */}
                <div className="p-2 bg-slate-50 rounded-lg flex flex-wrap items-center gap-3 text-xs border border-slate-100">
                  <span className="font-semibold text-slate-500 uppercase text-[10px]">Documentación RM:</span>
                  {participant.documents.map((doc, idx) => (
                    <span key={idx} className="flex items-center gap-1 text-[11px] text-slate-700 font-medium">
                      {doc.status === 'validado' ? (
                        <CheckCircle className="w-3.5 h-3.5 text-emerald-600" />
                      ) : (
                        <Clock className="w-3.5 h-3.5 text-amber-600" />
                      )}
                      <span>{doc.name}</span>
                    </span>
                  ))}
                </div>
              </div>
            );
          })}
        </div>

        {/* Right Column: Detailed Document & Compliance Sheet */}
        <div className="xl:col-span-4 sticky top-20 flex flex-col gap-4">
          {inspectingParticipant ? (
            <div className="bg-white rounded-xl border border-slate-200 shadow-xs overflow-hidden flex flex-col p-5 gap-4">
              <div>
                <span className="text-[10px] font-bold text-amber-800 uppercase tracking-wider block">
                  Ficha de Consulta y Cumplimiento
                </span>
                <h3 className="text-base font-bold text-slate-900 mt-0.5">
                  {inspectingParticipant.name}
                </h3>
                <span className="text-xs text-slate-500 font-mono">
                  RUT: {inspectingParticipant.rut} · {inspectingParticipant.zone}
                </span>
              </div>

              {/* Informative specs */}
              {inspectingParticipant.type === 'comercio' && (
                <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 flex flex-col gap-2 text-xs">
                  <div>
                    <span className="text-slate-500 block text-[11px]">Categoría Gastronómica:</span>
                    <span className="font-semibold text-slate-900">{inspectingParticipant.category}</span>
                  </div>
                  <div>
                    <span className="text-slate-500 block text-[11px]">Horarios de Atención:</span>
                    <span className="font-semibold text-slate-900">{inspectingParticipant.operatingHours}</span>
                  </div>
                  <span className="text-[10px] text-slate-400 italic">
                    * Edición de menús y promociones restringida a la app del comercio.
                  </span>
                </div>
              )}

              {/* Document List */}
              <div className="flex flex-col gap-2">
                <span className="text-xs font-bold text-slate-700 uppercase tracking-wider">
                  Expediente Legal & Sanitario
                </span>
                <div className="flex flex-col gap-2">
                  {inspectingParticipant.documents.map((doc, idx) => (
                    <div
                      key={idx}
                      className="p-2.5 bg-slate-50 rounded-lg border border-slate-200 flex items-center justify-between text-xs"
                    >
                      <div className="flex flex-col">
                        <span className="font-semibold text-slate-800">{doc.name}</span>
                        <span className="text-[11px] text-slate-500">Emisor: {doc.issuedBy}</span>
                      </div>
                      <span
                        className={`text-[10px] font-semibold px-2 py-0.5 rounded ${
                          doc.status === 'validado'
                            ? 'bg-emerald-100 text-emerald-800'
                            : 'bg-amber-100 text-amber-800'
                        }`}
                      >
                        {doc.status.toUpperCase()}
                      </span>
                    </div>
                  ))}
                </div>
              </div>

              {/* Settlement Account info */}
              <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 flex flex-col gap-1 text-xs">
                <span className="text-slate-500 font-medium">Cuenta Bancaria para Liquidación CLP:</span>
                <span className="font-mono font-semibold text-slate-900">
                  {inspectingParticipant.settlementAccount}
                </span>
                <span className="text-slate-500 font-mono text-[11px] mt-1">
                  Monto pendiente de dispersión: ${inspectingParticipant.pendingAmountClp.toLocaleString('es-CL')} CLP
                </span>
              </div>
            </div>
          ) : (
            <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-xs text-slate-500">
              Selecciona un comercio o repartidor para ver su ficha.
            </div>
          )}
        </div>
      </div>

      {/* MODAL DE SUSPENSION CON MOTIVO OBLIGATORIO */}
      {isSuspending && targetParticipant && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-xs">
          <div className="bg-white rounded-xl shadow-xl w-full max-w-lg p-5 flex flex-col gap-4 border border-red-200">
            <div className="flex items-center gap-2.5 text-red-700">
              <Ban className="w-5 h-5 text-red-600" />
              <div>
                <h3 className="text-base font-bold text-slate-900">
                  Confirmar Suspensión de {targetParticipant.name}
                </h3>
                <span className="text-xs text-slate-500">
                  RUT: {targetParticipant.rut} · {targetParticipant.type.toUpperCase()}
                </span>
              </div>
            </div>

            <p className="text-xs text-slate-600">
              La suspensión desconectará al titular inmediatamente de la asignación de pedidos en toda la Región Metropolitana.
            </p>

            <div>
              <label className="text-xs font-semibold text-slate-900 block mb-1">
                Motivo Obligatorio de Suspensión (Requerido por protocolo) *
              </label>
              <textarea
                value={suspensionReason}
                onChange={(e) => setSuspensionReason(e.target.value)}
                placeholder="Ej: Incumplimiento reiterado de tiempo de preparación, documentos sanitarios vencidos o reclamos graves..."
                rows={3}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-3 text-xs text-slate-900 focus:outline-none focus:ring-1 focus:ring-red-500"
              />
              <span className="text-[11px] text-slate-400 mt-1 block">
                Este motivo se archivará en la auditoría inmutable firmada criptográficamente.
              </span>
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
              <button
                onClick={() => setIsSuspending(false)}
                className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
              >
                Cancelar
              </button>
              <button
                onClick={handleConfirmSuspend}
                className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-xs font-bold shadow-xs flex items-center gap-1.5"
              >
                <Ban className="w-3.5 h-3.5" />
                <span>Confirmar Suspensión Formal</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
