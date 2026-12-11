import React, { useState } from 'react';
import { UserRole } from '../types';
import {
  BadgeDollarSign,
  TrendingUp,
  Clock,
  Building,
  MapPin,
  ShieldCheck,
  Download,
  Info,
  Calendar,
} from 'lucide-react';

interface MetricsViewProps {
  userRole: UserRole;
  onShowToast: (title: string, message: string, type: 'success' | 'warning' | 'info') => void;
}

export const MetricsView: React.FC<MetricsViewProps> = ({ userRole, onShowToast }) => {
  const [selectedPeriod, setSelectedPeriod] = useState('Últimos 30 días (Octubre)');
  const [selectedZone, setSelectedZone] = useState('Todas las Macro-Zonas');

  const handleExportCsv = () => {
    onShowToast('Reporte Generado', 'Archivo CSV contable consolidado descargado.', 'success');
  };

  return (
    <div className="flex flex-col gap-5">
      {/* Scope Disclaimer Banner */}
      <div className="bg-slate-100 rounded-xl p-4 border border-slate-200/80 flex items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="w-8 h-8 rounded-lg bg-blue-100 text-blue-700 flex items-center justify-center shrink-0">
            <Info className="w-4 h-4" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="font-bold text-xs text-slate-900 uppercase tracking-wider">
                Módulo de Consulta Económica y Operativa (Solo Lectura)
              </span>
              <span className="text-[10px] font-semibold text-slate-600 bg-white px-2 py-0.5 rounded border border-slate-200">
                Zero-PII Activo
              </span>
            </div>
            <p className="text-xs text-slate-500 mt-0.5">
              Valores agregados sin identificadores personales. La ejecución de transferencias y liquidaciones bancarias se realiza por la pasarela externa autorizada.
            </p>
          </div>
        </div>

        <button
          onClick={handleExportCsv}
          className="px-3 py-1.5 bg-white text-slate-900 border border-slate-200 hover:bg-slate-50 rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5 shrink-0"
        >
          <Download className="w-3.5 h-3.5" />
          <span>Exportar CSV Contable</span>
        </button>
      </div>

      {/* Primary Financial Separation: The 4 Golden Buckets */}
      <div className="flex flex-col gap-2">
        <div className="flex items-center justify-between px-1">
          <span className="text-xs font-bold text-slate-800 uppercase tracking-wider">
            Separación Financiera Transparente (Valores en Pesos Chilenos CLP)
          </span>
          <span className="text-[11px] font-mono text-slate-500">Auditado al día de hoy</span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {/* Card 1: Ventas Brutas Comercios */}
          <div className="bg-white rounded-xl border border-slate-200 p-4 shadow-xs flex flex-col justify-between">
            <div>
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-semibold text-slate-500 uppercase tracking-wider text-[10px]">
                  1. Facturado por Comercios
                </span>
                <span className="text-[10px] font-mono text-emerald-700 bg-emerald-50 px-1.5 py-0.2 rounded font-semibold">
                  +14.2% mes
                </span>
              </div>
              <span className="font-mono text-xl font-bold text-slate-900 block tabular-nums">
                $684.880.000
              </span>
              <span className="text-xs text-slate-400 mt-0.5 block">
                CLP Ventas brutas de comida
              </span>
            </div>
            <div className="pt-2 mt-3 border-t border-slate-100 flex justify-between text-xs text-slate-500">
              <span>Ticket promedio</span>
              <span className="font-mono font-semibold text-slate-700">$13.999 CLP</span>
            </div>
          </div>

          {/* Card 2: Ingresos FlashDrop */}
          <div className="bg-white rounded-xl border border-amber-200 p-4 shadow-xs flex flex-col justify-between bg-amber-50/20">
            <div>
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-semibold text-amber-900 uppercase tracking-wider text-[10px]">
                  2. Ingresos FlashDrop
                </span>
                <span className="text-[10px] font-mono text-amber-800 bg-amber-100 px-1.5 py-0.2 rounded font-semibold">
                  Margen 15.0%
                </span>
              </div>
              <span className="font-mono text-xl font-bold text-amber-800 block tabular-nums">
                $102.732.000
              </span>
              <span className="text-xs text-slate-500 mt-0.5 block">
                Comisión plataforma + tarifa de servicio
              </span>
            </div>
            <div className="pt-2 mt-3 border-t border-amber-100 flex justify-between text-xs text-slate-600">
              <span>Tarifa unitaria prom.</span>
              <span className="font-mono font-semibold text-slate-800">$2.100 CLP</span>
            </div>
          </div>

          {/* Card 3: Custodia por Pagar Comercios */}
          <div className="bg-white rounded-xl border border-slate-200 p-4 shadow-xs flex flex-col justify-between">
            <div>
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-semibold text-slate-500 uppercase tracking-wider text-[10px]">
                  3. Custodia Comercios
                </span>
                <span className="text-[10px] font-mono text-slate-600 bg-slate-100 px-1.5 py-0.2 rounded">
                  Corte Semanal
                </span>
              </div>
              <span className="font-mono text-xl font-bold text-slate-900 block tabular-nums">
                $142.300.000
              </span>
              <span className="text-xs text-slate-400 mt-0.5 block">
                CLP Acumulado pendiente liquidar
              </span>
            </div>
            <div className="pt-2 mt-3 border-t border-slate-100 flex justify-between text-xs text-slate-500">
              <span>Locales bancarizados</span>
              <span className="font-mono font-semibold text-slate-700">394 locales</span>
            </div>
          </div>

          {/* Card 4: Custodia por Pagar Repartidores */}
          <div className="bg-white rounded-xl border border-slate-200 p-4 shadow-xs flex flex-col justify-between">
            <div>
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-semibold text-slate-500 uppercase tracking-wider text-[10px]">
                  4. Custodia Repartidores
                </span>
                <span className="text-[10px] font-mono text-slate-600 bg-slate-100 px-1.5 py-0.2 rounded">
                  Ciclo Semanal
                </span>
              </div>
              <span className="font-mono text-xl font-bold text-slate-900 block tabular-nums">
                $38.940.000
              </span>
              <span className="text-xs text-slate-400 mt-0.5 block">
                Honorarios despacho + incentivos
              </span>
            </div>
            <div className="pt-2 mt-3 border-t border-slate-100 flex justify-between text-xs text-slate-500">
              <span>Tarifa base despacho</span>
              <span className="font-mono font-semibold text-slate-700">$2.450 CLP</span>
            </div>
          </div>
        </div>

        {/* Supplementary Buckets: Tips, Promos, Refunds (Critical Proposal Requirement) */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-3 mt-1">
          <div className="bg-slate-50 p-3 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
            <div>
              <span className="font-semibold text-slate-600 block uppercase text-[10px]">
                Propinas Directas Repartidores
              </span>
              <span className="font-mono font-bold text-emerald-700 text-sm">
                $18.420.000 CLP
              </span>
              <span className="text-[10px] text-slate-400 block mt-0.5">
                100% íntegro transferido a choferes
              </span>
            </div>
            <span className="text-emerald-600 font-semibold text-xs">0% retención</span>
          </div>

          <div className="bg-slate-50 p-3 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
            <div>
              <span className="font-semibold text-slate-600 block uppercase text-[10px]">
                Promociones de Comercios
              </span>
              <span className="font-mono font-bold text-slate-700 text-sm">
                -$12.350.000 CLP
              </span>
              <span className="text-[10px] text-slate-400 block mt-0.5">
                Asumidas voluntariamente por locales
              </span>
            </div>
            <span className="text-slate-500 font-semibold text-xs">Descuento local</span>
          </div>

          <div className="bg-slate-50 p-3 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
            <div>
              <span className="font-semibold text-slate-600 block uppercase text-[10px]">
                Reembolsos por Incidentes
              </span>
              <span className="font-mono font-bold text-red-700 text-sm">
                -$3.180.000 CLP
              </span>
              <span className="text-[10px] text-slate-400 block mt-0.5">
                0.46% sobre ventas brutas totales
              </span>
            </div>
            <span className="text-red-700 font-semibold text-xs">Compensaciones</span>
          </div>
        </div>
      </div>

      {/* Operational Cycle Funnel & Macro-Zone Table */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left: Cycle Times Between Stages (5 cols) */}
        <div className="lg:col-span-5 bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <Clock className="w-4 h-4 text-amber-600" />
              <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                Tiempos Promedio entre Etapas
              </h3>
            </div>
            <span className="font-mono font-bold text-xs text-amber-900 bg-amber-100 px-2 py-0.5 rounded">
              Total: 41 min
            </span>
          </div>

          <div className="flex flex-col gap-3">
            {/* Step 1 */}
            <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
              <div className="flex items-center gap-2.5">
                <span className="w-6 h-6 rounded-full bg-slate-200 font-bold text-slate-800 flex items-center justify-center text-xs">
                  1
                </span>
                <div>
                  <span className="font-semibold text-slate-900 block">Aceptación a Preparación</span>
                  <span className="text-[11px] text-slate-500">Cocina & empaque en local</span>
                </div>
              </div>
              <div className="text-right font-mono">
                <span className="font-bold text-slate-900 block">14 min</span>
                <span className="text-[10px] text-slate-400">34.1%</span>
              </div>
            </div>

            {/* Step 2 */}
            <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
              <div className="flex items-center gap-2.5">
                <span className="w-6 h-6 rounded-full bg-slate-200 font-bold text-slate-800 flex items-center justify-center text-xs">
                  2
                </span>
                <div>
                  <span className="font-semibold text-slate-900 block">Retiro de Repartidor</span>
                  <span className="text-[11px] text-slate-500">Asignación, arribo y check-in</span>
                </div>
              </div>
              <div className="text-right font-mono">
                <span className="font-bold text-slate-900 block">8 min</span>
                <span className="text-[10px] text-slate-400">19.5%</span>
              </div>
            </div>

            {/* Step 3 */}
            <div className="p-3 bg-slate-50 rounded-lg border border-slate-200 flex items-center justify-between text-xs">
              <div className="flex items-center gap-2.5">
                <span className="w-6 h-6 rounded-full bg-amber-200 font-bold text-amber-900 flex items-center justify-center text-xs">
                  3
                </span>
                <div>
                  <span className="font-semibold text-slate-900 block">Trayecto a Destino</span>
                  <span className="text-[11px] text-slate-500">Ruta vial Santiago & entrega</span>
                </div>
              </div>
              <div className="text-right font-mono">
                <span className="font-bold text-amber-800 block">19 min</span>
                <span className="text-[10px] text-slate-400">46.4%</span>
              </div>
            </div>
          </div>
        </div>

        {/* Right: Macro-Zones Table (7 cols) */}
        <div className="lg:col-span-7 bg-white rounded-xl border border-slate-200 p-5 shadow-xs flex flex-col gap-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <MapPin className="w-4 h-4 text-amber-600" />
              <h3 className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                Rendimiento por Macro-Zona RM (Zero-PII)
              </h3>
            </div>
            <span className="text-[11px] text-slate-400 font-mono">48.920 órdenes</span>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-slate-200 text-slate-500 uppercase tracking-wider text-[10px]">
                  <th className="py-2 px-2">Zona RM</th>
                  <th className="py-2 px-2 text-right">Pedidos</th>
                  <th className="py-2 px-2 text-right">Venta Bruta</th>
                  <th className="py-2 px-2 text-right">Ingreso FlashDrop</th>
                  <th className="py-2 px-2 text-right">SLA</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 font-mono">
                <tr className="hover:bg-slate-50">
                  <td className="py-2.5 px-2 font-sans font-semibold text-slate-800">
                    Las Condes & Vitacura
                  </td>
                  <td className="py-2.5 px-2 text-right text-slate-700">16.420</td>
                  <td className="py-2.5 px-2 text-right font-bold text-slate-900">$248.910.000</td>
                  <td className="py-2.5 px-2 text-right font-bold text-amber-800">$37.336.500</td>
                  <td className="py-2.5 px-2 text-right text-emerald-700 font-bold">97.2%</td>
                </tr>
                <tr className="hover:bg-slate-50">
                  <td className="py-2.5 px-2 font-sans font-semibold text-slate-800">
                    Providencia & Ñuñoa
                  </td>
                  <td className="py-2.5 px-2 text-right text-slate-700">15.110</td>
                  <td className="py-2.5 px-2 text-right font-bold text-slate-900">$205.420.000</td>
                  <td className="py-2.5 px-2 text-right font-bold text-amber-800">$30.813.000</td>
                  <td className="py-2.5 px-2 text-right text-emerald-700 font-bold">96.0%</td>
                </tr>
                <tr className="hover:bg-slate-50">
                  <td className="py-2.5 px-2 font-sans font-semibold text-slate-800">
                    Santiago Centro & Estación Central
                  </td>
                  <td className="py-2.5 px-2 text-right text-slate-700">11.240</td>
                  <td className="py-2.5 px-2 text-right font-bold text-slate-900">$146.220.000</td>
                  <td className="py-2.5 px-2 text-right font-bold text-amber-800">$21.933.000</td>
                  <td className="py-2.5 px-2 text-right text-amber-800 font-bold">94.4%</td>
                </tr>
                <tr className="hover:bg-slate-50">
                  <td className="py-2.5 px-2 font-sans font-semibold text-slate-800">
                    La Florida & San Miguel
                  </td>
                  <td className="py-2.5 px-2 text-right text-slate-700">6.150</td>
                  <td className="py-2.5 px-2 text-right font-bold text-slate-900">$84.330.000</td>
                  <td className="py-2.5 px-2 text-right font-bold text-amber-800">$12.649.500</td>
                  <td className="py-2.5 px-2 text-right text-emerald-700 font-bold">95.6%</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
};
