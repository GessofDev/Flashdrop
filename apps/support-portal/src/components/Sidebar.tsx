import React from 'react';
import {
  Flame,
  Package,
  AlertOctagon,
  Users,
  BadgeDollarSign,
  ShieldCheck,
  ChevronRight,
  Info,
} from 'lucide-react';

export type ActiveTab = 'triage' | 'pedidos' | 'incidentes' | 'participantes' | 'metricas' | 'personal';

interface SidebarProps {
  activeTab: ActiveTab;
  onTabChange: (tab: ActiveTab) => void;
  criticalCount: number;
  openIncidentsCount: number;
  pendingKycCount: number;
}

export const Sidebar: React.FC<SidebarProps> = ({
  activeTab,
  onTabChange,
  criticalCount,
  openIncidentsCount,
  pendingKycCount,
}) => {
  const navItems = [
    {
      id: 'triage' as ActiveTab,
      label: 'Triage por Criticidad',
      subtitle: 'Semáforo & Resolución',
      icon: Flame,
      badge: criticalCount > 0 ? `${criticalCount} críticos` : undefined,
      badgeColor: 'bg-red-100 text-red-700 border-red-200',
    },
    {
      id: 'pedidos' as ActiveTab,
      label: 'Monitoreo de Pedidos',
      subtitle: 'Flujo en vivo & historial',
      icon: Package,
    },
    {
      id: 'incidentes' as ActiveTab,
      label: 'Gestión de Incidentes',
      subtitle: 'Evidencia & resolución',
      icon: AlertOctagon,
      badge: openIncidentsCount > 0 ? `${openIncidentsCount} abiertos` : undefined,
      badgeColor: 'bg-amber-100 text-amber-800 border-amber-200',
    },
    {
      id: 'participantes' as ActiveTab,
      label: 'Comercios y Repartidores',
      subtitle: 'Revisión KYC & auditoría',
      icon: Users,
      badge: pendingKycCount > 0 ? `${pendingKycCount} pend.` : undefined,
      badgeColor: 'bg-blue-100 text-blue-800 border-blue-200',
    },
    {
      id: 'metricas' as ActiveTab,
      label: 'Métricas y Dinero',
      subtitle: 'Separación contable CLP',
      icon: BadgeDollarSign,
    },
    {
      id: 'personal' as ActiveTab,
      label: 'Personal y Auditoría',
      subtitle: 'Perfiles & hash SHA-256',
      icon: ShieldCheck,
    },
  ];

  return (
    <aside className="w-64 bg-white border-r border-slate-200 flex flex-col justify-between shrink-0 h-[calc(100vh-4rem)] sticky top-16 select-none">
      <div className="flex flex-col py-4">
        <div className="px-5 pb-3">
          <span className="text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
            Consola Operativa RM
          </span>
        </div>

        <nav className="flex flex-col gap-1 px-3">
          {navItems.map((item) => {
            const Icon = item.icon;
            const isActive = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => onTabChange(item.id)}
                className={`w-full flex items-center justify-between px-3 py-2.5 rounded-lg text-left transition-all ${
                  isActive
                    ? 'bg-amber-50 text-amber-950 font-semibold border border-amber-200/70 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900 hover:bg-slate-50 font-medium'
                }`}
              >
                <div className="flex items-center gap-3 min-w-0">
                  <div
                    className={`w-8 h-8 rounded-md flex items-center justify-center shrink-0 ${
                      isActive
                        ? 'bg-amber-600 text-white shadow-xs'
                        : 'bg-slate-100 text-slate-600'
                    }`}
                  >
                    <Icon className="w-4 h-4" />
                  </div>
                  <div className="flex flex-col min-w-0">
                    <span className="text-xs truncate leading-tight">{item.label}</span>
                    <span className="text-[10px] text-slate-400 truncate mt-0.5">
                      {item.subtitle}
                    </span>
                  </div>
                </div>

                {item.badge && (
                  <span
                    className={`text-[10px] font-semibold px-2 py-0.5 rounded-full border ${item.badgeColor} shrink-0`}
                  >
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>
      </div>

      {/* Operational Compliance Note */}
      <div className="p-4 border-t border-slate-200 bg-slate-50/60 m-3 rounded-lg border">
        <div className="flex items-start gap-2">
          <Info className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" />
          <div className="flex flex-col">
            <span className="text-xs font-semibold text-slate-900 leading-tight">
              Protocolo de Soporte
            </span>
            <p className="text-[11px] text-slate-500 leading-normal mt-1">
              Todo contacto y cambio de estado queda asentado en la auditoría inmutable de FlashDrop.
            </p>
          </div>
        </div>
      </div>
    </aside>
  );
};
