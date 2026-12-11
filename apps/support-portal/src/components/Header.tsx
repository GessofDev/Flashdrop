import React from 'react';
import { UserRole } from '../types';
import { Shield, Headphones, BarChart3, Clock, AlertTriangle, Download } from 'lucide-react';

interface HeaderProps {
  currentRole: UserRole;
  onRoleChange: (role: UserRole) => void;
  criticalCount: number;
  lastUpdated: string;
  onRefresh: () => void;
  isRefreshing: boolean;
}

export const Header: React.FC<HeaderProps> = ({
  currentRole,
  onRoleChange,
  criticalCount,
  lastUpdated,
  onRefresh,
  isRefreshing,
}) => {
  return (
    <header className="sticky top-0 z-30 h-16 bg-white border-b border-slate-200 px-6 flex items-center justify-between gap-6 shadow-xs">
      {/* Zone 1: Brand & Operational Zone */}
      <div className="flex items-center gap-4 shrink-0">
        <div className="flex items-center gap-2.5">
          <div className="w-8 h-8 rounded-lg bg-amber-600 text-white flex items-center justify-center font-bold text-sm tracking-tight shadow-xs">
            FD
          </div>
          <div className="flex flex-col">
            <span className="text-base font-bold text-slate-900 tracking-tight leading-none">
              FlashDrop Ops
            </span>
            <span className="text-[11px] font-mono font-medium text-slate-500 uppercase tracking-wider mt-0.5">
              Hub Santiago RM
            </span>
          </div>
        </div>

        <div className="hidden md:flex items-center gap-2 pl-4 border-l border-slate-200 text-xs text-slate-600">
          <span className="inline-block w-2 h-2 rounded-full bg-emerald-500"></span>
          <span>Red Operativa Activa</span>
          <span className="text-slate-300">·</span>
          <span className="font-mono text-slate-500">SLA 99.4%</span>
        </div>
      </div>

      {/* Zone 2: Profile Switcher (Governance Contract) */}
      <div className="hidden lg:flex items-center gap-2 bg-slate-100 p-1 rounded-lg border border-slate-200/80">
        <span className="text-xs text-slate-500 px-2 font-medium">Perfil activo:</span>
        <button
          onClick={() => onRoleChange('soporte')}
          className={`flex items-center gap-1.5 px-3 py-1 text-xs font-semibold rounded-md transition-colors whitespace-nowrap ${
            currentRole === 'soporte'
              ? 'bg-white text-slate-900 shadow-xs border border-slate-200/60'
              : 'text-slate-600 hover:text-slate-900'
          }`}
          title="Atención de pedidos, despacho en vivo y resolución de incidentes"
        >
          <Headphones className="w-3.5 h-3.5 text-amber-600" />
          <span>Soporte Operativo</span>
        </button>

        <button
          onClick={() => onRoleChange('analisis')}
          className={`flex items-center gap-1.5 px-3 py-1 text-xs font-semibold rounded-md transition-colors whitespace-nowrap ${
            currentRole === 'analisis'
              ? 'bg-white text-slate-900 shadow-xs border border-slate-200/60'
              : 'text-slate-600 hover:text-slate-900'
          }`}
          title="Consulta de métricas y dinero (Zero-PII, solo lectura)"
        >
          <BarChart3 className="w-3.5 h-3.5 text-blue-600" />
          <span>Análisis de Negocio</span>
        </button>

        <button
          onClick={() => onRoleChange('admin')}
          className={`flex items-center gap-1.5 px-3 py-1 text-xs font-semibold rounded-md transition-colors whitespace-nowrap ${
            currentRole === 'admin'
              ? 'bg-white text-slate-900 shadow-xs border border-slate-200/60'
              : 'text-slate-600 hover:text-slate-900'
          }`}
          title="Gobernanza completa, aprobación de altas, suspensiones y auditoría SHA-256"
        >
          <Shield className="w-3.5 h-3.5 text-purple-600" />
          <span>Administración</span>
        </button>
      </div>

      {/* Zone 3: Sync & User Profile */}
      <div className="flex items-center gap-4 shrink-0">
        {criticalCount > 0 && (
          <div className="hidden sm:flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-red-50 text-red-700 border border-red-200 text-xs font-medium">
            <span className="w-2 h-2 rounded-full bg-red-600 animate-pulse"></span>
            <span className="font-semibold tabular-nums">{criticalCount}</span>
            <span>críticos</span>
          </div>
        )}

        {/* Direct Download Button */}
        <a
          href="/flashdrop-admin.zip"
          download="flashdrop-admin.zip"
          className="flex items-center gap-1.5 px-3 py-1.5 text-xs font-bold text-amber-900 bg-amber-100 hover:bg-amber-200 border border-amber-300 rounded-md transition-colors shadow-xs"
          title="Descargar código fuente completo en archivo .zip"
        >
          <Download className="w-3.5 h-3.5 text-amber-800" />
          <span>Descargar .ZIP</span>
        </a>

        <button
          onClick={onRefresh}
          disabled={isRefreshing}
          className="flex items-center gap-1 px-2.5 py-1 text-xs font-medium text-slate-600 hover:text-slate-900 bg-slate-50 hover:bg-slate-100 rounded-md border border-slate-200 transition-colors"
          title="Actualizar telemetría de red"
        >
          <Clock className={`w-3.5 h-3.5 text-slate-500 ${isRefreshing ? 'animate-spin' : ''}`} />
          <span className="hidden sm:inline font-mono">{lastUpdated}</span>
        </button>

        <div className="flex items-center gap-2.5 pl-2 border-l border-slate-200">
          <div className="w-8 h-8 rounded-full bg-amber-100 border border-amber-300 text-amber-900 flex items-center justify-center font-bold text-xs">
            VM
          </div>
          <div className="hidden md:flex flex-col text-left">
            <span className="text-xs font-semibold text-slate-900 leading-tight">
              Valentina Morales
            </span>
            <span className="text-[10px] text-slate-500 font-medium">
              Jefa de Operaciones · RM
            </span>
          </div>
        </div>
      </div>
    </header>
  );
};
