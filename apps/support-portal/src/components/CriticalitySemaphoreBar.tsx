import React from 'react';
import { Criticality } from '../types';
import { ArrowUpDown, AlertCircle, Clock, CheckCircle2, Filter } from 'lucide-react';

export type SemaphoreFilter = 'all' | Criticality;
export type SortOption = 'criticality' | 'delay_desc' | 'time_recent' | 'zone';

interface CriticalitySemaphoreBarProps {
  currentFilter: SemaphoreFilter;
  onFilterChange: (filter: SemaphoreFilter) => void;
  currentSort: SortOption;
  onSortChange: (sort: SortOption) => void;
  selectedZone: string;
  onZoneChange: (zone: string) => void;
  counts: {
    total: number;
    critical: number;
    warning: number;
    nominal: number;
  };
}

export const CriticalitySemaphoreBar: React.FC<CriticalitySemaphoreBarProps> = ({
  currentFilter,
  onFilterChange,
  currentSort,
  onSortChange,
  selectedZone,
  onZoneChange,
  counts,
}) => {
  return (
    <div className="bg-white rounded-xl border border-slate-200 p-4 shadow-xs flex flex-col gap-3">
      {/* Top Row: Semaphore Segmented Controller */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div className="flex items-center gap-2">
          <div className="flex items-center gap-1.5 font-bold text-xs uppercase tracking-wider text-slate-500 mr-2">
            <span>Semáforo Operativo</span>
          </div>

          <div className="flex items-center gap-1.5 p-1 bg-slate-100 rounded-lg border border-slate-200/80 flex-wrap sm:flex-nowrap">
            {/* Todos */}
            <button
              onClick={() => onFilterChange('all')}
              className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-semibold transition-all ${
                currentFilter === 'all'
                  ? 'bg-white text-slate-900 shadow-xs border border-slate-200'
                  : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              <span>Todos</span>
              <span className="font-mono text-[11px] px-1.5 py-0.2 rounded bg-slate-200/70 text-slate-700">
                {counts.total}
              </span>
            </button>

            {/* 🔴 Semáforo Rojo - Crítico */}
            <button
              onClick={() => onFilterChange('critical')}
              className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-semibold transition-all ${
                currentFilter === 'critical'
                  ? 'bg-red-600 text-white shadow-xs'
                  : 'text-red-700 hover:bg-red-50'
              }`}
            >
              <span
                className={`w-2.5 h-2.5 rounded-full ${
                  currentFilter === 'critical' ? 'bg-white animate-pulse' : 'bg-red-600'
                }`}
              ></span>
              <span>Críticos</span>
              <span
                className={`font-mono text-[11px] px-1.5 py-0.2 rounded ${
                  currentFilter === 'critical'
                    ? 'bg-red-700 text-white'
                    : 'bg-red-100 text-red-800'
                }`}
              >
                {counts.critical}
              </span>
            </button>

            {/* 🟡 Semáforo Amarillo - En Riesgo */}
            <button
              onClick={() => onFilterChange('warning')}
              className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-semibold transition-all ${
                currentFilter === 'warning'
                  ? 'bg-amber-600 text-white shadow-xs'
                  : 'text-amber-800 hover:bg-amber-50'
              }`}
            >
              <span
                className={`w-2.5 h-2.5 rounded-full ${
                  currentFilter === 'warning' ? 'bg-white' : 'bg-amber-500'
                }`}
              ></span>
              <span>En Riesgo</span>
              <span
                className={`font-mono text-[11px] px-1.5 py-0.2 rounded ${
                  currentFilter === 'warning'
                    ? 'bg-amber-700 text-white'
                    : 'bg-amber-100 text-amber-900'
                }`}
              >
                {counts.warning}
              </span>
            </button>

            {/* 🟢 Semáforo Verde - Flujo Normal */}
            <button
              onClick={() => onFilterChange('nominal')}
              className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-semibold transition-all ${
                currentFilter === 'nominal'
                  ? 'bg-emerald-600 text-white shadow-xs'
                  : 'text-emerald-800 hover:bg-emerald-50'
              }`}
            >
              <span
                className={`w-2.5 h-2.5 rounded-full ${
                  currentFilter === 'nominal' ? 'bg-white' : 'bg-emerald-600'
                }`}
              ></span>
              <span>Nominal / Puntual</span>
              <span
                className={`font-mono text-[11px] px-1.5 py-0.2 rounded ${
                  currentFilter === 'nominal'
                    ? 'bg-emerald-700 text-white'
                    : 'bg-emerald-100 text-emerald-800'
                }`}
              >
                {counts.nominal}
              </span>
            </button>
          </div>
        </div>

        {/* Sort & Order Dropdown */}
        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2 text-xs">
            <ArrowUpDown className="w-3.5 h-3.5 text-slate-400" />
            <span className="text-slate-500 font-medium">Ordenar:</span>
            <select
              value={currentSort}
              onChange={(e) => onSortChange(e.target.value as SortOption)}
              className="bg-slate-50 border border-slate-200 rounded-md px-2.5 py-1 text-xs font-semibold text-slate-800 focus:outline-none focus:ring-1 focus:ring-amber-500 cursor-pointer"
            >
              <option value="criticality">Mayor Criticidad (Rojo → Verde)</option>
              <option value="delay_desc">Mayor demora acumulada (min)</option>
              <option value="time_recent">Hora más reciente</option>
              <option value="zone">Comuna / Macro-Zona</option>
            </select>
          </div>
        </div>
      </div>

      {/* Sub-toolbar: Meaning of each level + Zone filter */}
      <div className="pt-2 border-t border-slate-100 flex flex-wrap items-center justify-between gap-3 text-xs">
        <div className="flex items-center gap-4 text-[11px] text-slate-500">
          <span className="flex items-center gap-1.5">
            <span className="w-2 h-2 rounded-full bg-red-600"></span>
            <strong className="text-slate-700">Rojo:</strong> Demora &gt;15 min o bloqueo de ruta
          </span>
          <span className="text-slate-300">·</span>
          <span className="flex items-center gap-1.5">
            <span className="w-2 h-2 rounded-full bg-amber-500"></span>
            <strong className="text-slate-700">Amarillo:</strong> Demora 5–15 min o espera cocina
          </span>
          <span className="text-slate-300">·</span>
          <span className="flex items-center gap-1.5">
            <span className="w-2 h-2 rounded-full bg-emerald-600"></span>
            <strong className="text-slate-700">Verde:</strong> En tiempo (margen &lt;5 min)
          </span>
        </div>

        <div className="flex items-center gap-2">
          <Filter className="w-3.5 h-3.5 text-slate-400" />
          <span className="text-slate-500 text-[11px] font-medium">Zona RM:</span>
          <div className="flex items-center gap-1">
            {['Todas', 'Providencia', 'Las Condes', 'Santiago Centro'].map((z) => (
              <button
                key={z}
                onClick={() => onZoneChange(z)}
                className={`px-2 py-0.5 rounded text-[11px] font-medium transition-colors ${
                  selectedZone === z
                    ? 'bg-slate-900 text-white'
                    : 'text-slate-600 hover:bg-slate-100'
                }`}
              >
                {z}
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
