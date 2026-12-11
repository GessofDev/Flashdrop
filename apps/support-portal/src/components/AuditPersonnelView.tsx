import React, { useState } from 'react';
import { AuditLogEntry, UserRole } from '../types';
import {
  ShieldCheck,
  KeyRound,
  UserPlus,
  Shield,
  FileCheck2,
  Lock,
  Search,
  CheckCircle,
  AlertTriangle,
  History,
} from 'lucide-react';

interface AuditPersonnelViewProps {
  auditLogs: AuditLogEntry[];
  userRole: UserRole;
  onAddAuditLog: (action: string, entity: string, reason: string) => void;
  onShowToast: (title: string, message: string, type: 'success' | 'warning' | 'info') => void;
}

export const AuditPersonnelView: React.FC<AuditPersonnelViewProps> = ({
  auditLogs,
  userRole,
  onAddAuditLog,
  onShowToast,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [isAssigningRole, setIsAssigningRole] = useState(false);
  const [operatorName, setOperatorName] = useState('');
  const [operatorEmail, setOperatorEmail] = useState('');
  const [assignedRole, setAssignedRole] = useState<UserRole>('soporte');
  const [assignReason, setAssignReason] = useState('');

  const filteredLogs = auditLogs.filter((log) => {
    if (!searchQuery.trim()) return true;
    const q = searchQuery.toLowerCase();
    return (
      log.author.toLowerCase().includes(q) ||
      log.action.toLowerCase().includes(q) ||
      log.entityAffected.toLowerCase().includes(q) ||
      log.reason.toLowerCase().includes(q)
    );
  });

  const handleConfirmAssignment = () => {
    if (userRole !== 'admin') {
      alert('Solo el Responsable de Administración puede otorgar o modificar credenciales de personal.');
      return;
    }
    if (!operatorName.trim() || !assignReason.trim()) {
      alert('Debe ingresar el nombre del colaborador y el motivo obligatorio para la auditoría.');
      return;
    }

    onAddAuditLog(
      `Asignación de Perfil (${assignedRole.toUpperCase()})`,
      `${operatorName} (${operatorEmail || 'email interno'})`,
      assignReason
    );
    onShowToast(
      'Perfil Asignado y Firmado',
      `Acceso configurado para ${operatorName} con bloque SHA-256.`,
      'success'
    );
    setIsAssigningRole(false);
    setOperatorName('');
    setOperatorEmail('');
    setAssignReason('');
  };

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-purple-700 uppercase tracking-wider mb-1">
            <ShieldCheck className="w-4 h-4 text-purple-600" />
            <span>Gobernanza Operativa & Cumplimiento</span>
          </div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Control de Accesos, Perfiles y Auditoría Inmutable
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Trazabilidad criptográfica SHA-256 de cada decisión operativa, suspensiones y autorizaciones.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={() => onShowToast('Tokens Auditados', '24 credenciales SSO verificadas sin anomalías.', 'info')}
            className="px-3 py-1.5 bg-white border border-slate-200 hover:bg-slate-50 text-slate-800 rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
          >
            <KeyRound className="w-3.5 h-3.5 text-slate-500" />
            <span>Auditar Tokens</span>
          </button>

          <button
            onClick={() => setIsAssigningRole(true)}
            className="px-3.5 py-1.5 bg-amber-600 hover:bg-amber-700 text-white rounded-lg text-xs font-bold shadow-xs flex items-center gap-1.5"
          >
            <UserPlus className="w-3.5 h-3.5" />
            <span>Asignar Nuevo Perfil</span>
          </button>
        </div>
      </div>

      {/* Role Matrix Card */}
      <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-4">
        <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
          Matriz de Facultades por Perfil
        </h3>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 text-xs">
          {/* Soporte */}
          <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200 flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <span className="font-bold text-slate-900">Soporte Operativo</span>
              <span className="text-[10px] bg-amber-100 text-amber-800 px-2 py-0.5 rounded font-semibold">14 cuentas</span>
            </div>
            <p className="text-slate-600 text-[11px]">
              Atención de despachos en vivo, triage semáforo, registro y seguimiento de incidentes, comunicación con cliente/chofer.
            </p>
            <div className="pt-2 border-t border-slate-200 flex flex-col gap-1 text-[11px] text-slate-600">
              <span className="text-emerald-700 font-medium">✓ Despacho y triage en vivo</span>
              <span className="text-emerald-700 font-medium">✓ Reasignación de choferes</span>
              <span className="text-red-700 font-medium">✕ Suspensión formal de cuentas</span>
            </div>
          </div>

          {/* Análisis */}
          <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200 flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <span className="font-bold text-slate-900">Análisis del Negocio</span>
              <span className="text-[10px] bg-blue-100 text-blue-800 px-2 py-0.5 rounded font-semibold">4 cuentas</span>
            </div>
            <p className="text-slate-600 text-[11px]">
              Consulta de métricas, reportes por macro-zona, SLA y salud financiera. Zero-PII sin identificadores personales.
            </p>
            <div className="pt-2 border-t border-slate-200 flex flex-col gap-1 text-[11px] text-slate-600">
              <span className="text-emerald-700 font-medium">✓ Métricas agregadas y SLA</span>
              <span className="text-emerald-700 font-medium">✓ Exportación CSV contable</span>
              <span className="text-red-700 font-medium">✕ Sin edición ni despacho</span>
            </div>
          </div>

          {/* Admin */}
          <div className="p-3.5 bg-purple-50/50 rounded-xl border border-purple-200 flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <span className="font-bold text-purple-950">Responsable Administración</span>
              <span className="text-[10px] bg-purple-100 text-purple-800 px-2 py-0.5 rounded font-semibold">6 cuentas</span>
            </div>
            <p className="text-slate-600 text-[11px]">
              Gobernanza completa, autorización de altas, suspensión de participantes con motivo obligatorio y asignación de credenciales.
            </p>
            <div className="pt-2 border-t border-purple-200 flex flex-col gap-1 text-[11px] text-purple-950 font-medium">
              <span>✓ Aprobación y suspensión legal</span>
              <span>✓ Gestión de roles y credenciales</span>
              <span>✓ Acceso a bitácora SHA-256</span>
            </div>
          </div>
        </div>
      </div>

      {/* Immutable SHA-256 Audit Log Table */}
      <div className="bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-3">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <History className="w-4 h-4 text-amber-600" />
            <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
              Historial de Auditoría Inmutable (Registro de Acciones Internas)
            </h3>
          </div>

          <div className="relative min-w-[200px]">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Filtrar por autor o acción..."
              className="w-full bg-slate-50 border border-slate-200 rounded-lg pl-9 pr-3 py-1.5 text-xs text-slate-900 focus:outline-none"
            />
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-slate-200 text-slate-500 uppercase tracking-wider text-[10px]">
                <th className="py-2.5 px-3">Fecha / Hora</th>
                <th className="py-2.5 px-3">Usuario Responsable</th>
                <th className="py-2.5 px-3">Acción Realizada</th>
                <th className="py-2.5 px-3">Entidad Afectada</th>
                <th className="py-2.5 px-3">Motivo Registrado</th>
                <th className="py-2.5 px-3 text-right">Hash SHA-256</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filteredLogs.map((log) => (
                <tr key={log.id} className="hover:bg-slate-50/80 transition-colors">
                  <td className="py-3 px-3 font-mono text-slate-500 whitespace-nowrap">
                    {log.timestamp}
                  </td>
                  <td className="py-3 px-3 whitespace-nowrap">
                    <span className="font-semibold text-slate-900 block">{log.author}</span>
                    <span className="text-[10px] font-mono text-slate-400">{log.authorId}</span>
                  </td>
                  <td className="py-3 px-3 whitespace-nowrap">
                    <span className="font-semibold px-2 py-0.5 rounded bg-slate-100 text-slate-800 border border-slate-200 text-[11px]">
                      {log.action}
                    </span>
                  </td>
                  <td className="py-3 px-3 font-medium text-slate-900 whitespace-nowrap">
                    {log.entityAffected}
                  </td>
                  <td className="py-3 px-3 text-slate-600 max-w-xs">
                    {log.reason}
                  </td>
                  <td className="py-3 px-3 text-right font-mono text-[11px] text-slate-500">
                    <span className="p-1 rounded bg-slate-100 border border-slate-200">
                      {log.verificationHash}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* MODAL: ASIGNAR NUEVO PERFIL */}
      {isAssigningRole && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-xs">
          <div className="bg-white rounded-xl shadow-xl w-full max-w-lg p-5 flex flex-col gap-4 border border-slate-200">
            <div>
              <h3 className="text-base font-bold text-slate-900">
                Asignación de Perfil Interno de Acceso
              </h3>
              <p className="text-xs text-slate-500 mt-0.5">
                La delegación de permisos queda firmada en la auditoría inmutable de FlashDrop.
              </p>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">Nombre Completo *</label>
                <input
                  type="text"
                  value={operatorName}
                  onChange={(e) => setOperatorName(e.target.value)}
                  placeholder="Ej: Camilo Gómez"
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900"
                />
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-700 block mb-1">Correo Institucional</label>
                <input
                  type="email"
                  value={operatorEmail}
                  onChange={(e) => setOperatorEmail(e.target.value)}
                  placeholder="c.gomez@flashdrop.cl"
                  className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900"
                />
              </div>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-700 block mb-1">Nivel de Acceso</label>
              <select
                value={assignedRole}
                onChange={(e) => setAssignedRole(e.target.value as UserRole)}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs font-semibold text-slate-900"
              >
                <option value="soporte">Soporte Operativo (Triage, despacho en vivo & incidentes)</option>
                <option value="analisis">Análisis del Negocio (Solo consulta, métricas agregadas)</option>
                <option value="admin">Responsable de Administración (Control total & auditoría)</option>
              </select>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-700 block mb-1">Motivo / Fundamento del Alta *</label>
              <textarea
                value={assignReason}
                onChange={(e) => setAssignReason(e.target.value)}
                placeholder="Fundamento laboral o asignación de turno..."
                rows={2}
                className="w-full bg-slate-50 border border-slate-200 rounded-lg p-2.5 text-xs text-slate-900"
              />
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
              <button
                onClick={() => setIsAssigningRole(false)}
                className="px-3 py-1.5 text-xs text-slate-600 hover:text-slate-900"
              >
                Cancelar
              </button>
              <button
                onClick={handleConfirmAssignment}
                className="px-4 py-2 bg-purple-600 hover:bg-purple-700 text-white rounded-lg text-xs font-bold shadow-xs"
              >
                Confirmar y Firmar en Auditoría
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
