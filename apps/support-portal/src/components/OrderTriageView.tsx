import React, { useState } from 'react';
import { Order, UserRole, Criticality } from '../types';
import { CriticalitySemaphoreBar, SemaphoreFilter, SortOption } from './CriticalitySemaphoreBar';
import {
  AlertTriangle,
  Clock,
  CheckCircle2,
  Phone,
  Store,
  Bike,
  User,
  Search,
  ArrowRight,
  ShieldAlert,
  ChevronRight,
  Receipt,
  KeyRound,
  ExternalLink,
  MapPin,
  Flame,
} from 'lucide-react';

interface OrderTriageViewProps {
  orders: Order[];
  userRole: UserRole;
  onOpenResolutionModal: (order: Order) => void;
  onUpdateOrder: (order: Order) => void;
}

export const OrderTriageView: React.FC<OrderTriageViewProps> = ({
  orders,
  userRole,
  onOpenResolutionModal,
  onUpdateOrder,
}) => {
  const [filter, setFilter] = useState<SemaphoreFilter>('all');
  const [sortOption, setSortOption] = useState<SortOption>('criticality');
  const [selectedZone, setSelectedZone] = useState('Todas');
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedOrderId, setSelectedOrderId] = useState<string>(orders[0]?.id || '#FD-8941');

  // Counts for traffic light
  const counts = {
    total: orders.length,
    critical: orders.filter((o) => o.criticality === 'critical').length,
    warning: orders.filter((o) => o.criticality === 'warning').length,
    nominal: orders.filter((o) => o.criticality === 'nominal').length,
  };

  // Filter & sort
  let filtered = orders.filter((o) => {
    if (filter !== 'all' && o.criticality !== filter) return false;
    if (selectedZone !== 'Todas' && o.zone !== selectedZone) return false;
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      const matchId = o.id.toLowerCase().includes(q);
      const matchMerchant = o.merchant.name.toLowerCase().includes(q);
      const matchCustomer = o.customer.name.toLowerCase().includes(q);
      const matchCourier = o.courier?.name.toLowerCase().includes(q);
      if (!matchId && !matchMerchant && !matchCustomer && !matchCourier) return false;
    }
    return true;
  });

  // Sort logic
  filtered.sort((a, b) => {
    if (sortOption === 'criticality') {
      const weight = { critical: 3, warning: 2, nominal: 1 };
      if (weight[b.criticality] !== weight[a.criticality]) {
        return weight[b.criticality] - weight[a.criticality];
      }
      return b.delayMinutes - a.delayMinutes;
    }
    if (sortOption === 'delay_desc') {
      return b.delayMinutes - a.delayMinutes;
    }
    if (sortOption === 'time_recent') {
      return b.createdAt.localeCompare(a.createdAt);
    }
    if (sortOption === 'zone') {
      return a.zone.localeCompare(b.zone);
    }
    return 0;
  });

  const selectedOrder = filtered.find((o) => o.id === selectedOrderId) || filtered[0];

  return (
    <div className="flex flex-col gap-5">
      {/* Title & Context */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-xs font-semibold text-amber-700 uppercase tracking-wider mb-1">
            <Flame className="w-4 h-4 text-amber-600" />
            <span>Centro de Triage Operativo RM</span>
          </div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Supervisión de Pedidos Clasificados por Criticidad
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Prioriza pedidos y registra decisiones de soporte con los datos de esta instalación.
          </p>
        </div>

        {/* Live Search */}
        <div className="relative min-w-[260px] max-w-sm">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Buscar pedido, comercio, chofer..."
            className="w-full bg-white border border-slate-200 rounded-lg pl-9 pr-3 py-2 text-xs text-slate-900 placeholder:text-slate-400 focus:outline-none focus:ring-1 focus:ring-amber-500 shadow-xs"
          />
        </div>
      </div>

      {/* Criticality Semaphore Bar */}
      <CriticalitySemaphoreBar
        currentFilter={filter}
        onFilterChange={setFilter}
        currentSort={sortOption}
        onSortChange={setSortOption}
        selectedZone={selectedZone}
        onZoneChange={setSelectedZone}
        counts={counts}
      />

      {/* Split Workspace: Left = Triage Cards Queue / Right = Support Inspector */}
      <div className="grid grid-cols-1 xl:grid-cols-12 gap-5 items-start">
        {/* Left Column: Triage List sorted by urgency (7 cols) */}
        <div className="xl:col-span-7 flex flex-col gap-3">
          <div className="flex items-center justify-between px-1 text-xs">
            <span className="font-semibold text-slate-700">
              Cola de Despacho ({filtered.length} órdenes en vista)
            </span>
            <span className="text-slate-500 text-[11px]">
              {sortOption === 'criticality' && 'Prioridad: 🔴 Crítico → 🟡 En Riesgo → 🟢 Nominal'}
            </span>
          </div>

          {filtered.length === 0 ? (
            <div className="bg-white rounded-xl border border-slate-200 p-8 text-center flex flex-col items-center justify-center">
              <CheckCircle2 className="w-8 h-8 text-emerald-500 mb-2" />
              <span className="text-sm font-semibold text-slate-900">
                No hay pedidos en este nivel de filtro
              </span>
              <p className="text-xs text-slate-500 mt-1">
                La red opera sin contingencias registradas para los criterios seleccionados.
              </p>
              <button
                onClick={() => {
                  setFilter('all');
                  setSelectedZone('Todas');
                  setSearchQuery('');
                }}
                className="mt-3 px-3 py-1.5 text-xs font-semibold text-amber-700 bg-amber-50 rounded-lg hover:bg-amber-100"
              >
                Restablecer todos los filtros
              </button>
            </div>
          ) : (
            filtered.map((order) => {
              const isSelected = order.id === selectedOrderId;
              const isCritical = order.criticality === 'critical';
              const isWarning = order.criticality === 'warning';
              const isNominal = order.criticality === 'nominal';

              return (
                <div
                  key={order.id}
                  onClick={() => setSelectedOrderId(order.id)}
                  className={`bg-white rounded-xl border transition-all cursor-pointer relative overflow-hidden ${
                    isSelected
                      ? 'border-amber-500 ring-2 ring-amber-500/20 shadow-md'
                      : 'border-slate-200 hover:border-slate-300 shadow-xs'
                  }`}
                >
                  {/* Left Traffic Light Semantic Indicator Bar */}
                  <div
                    className={`absolute left-0 top-0 bottom-0 w-2 ${
                      isCritical ? 'bg-red-600' : isWarning ? 'bg-amber-500' : 'bg-emerald-500'
                    }`}
                  ></div>

                  <div className="p-4 pl-5 flex flex-col gap-2.5">
                    {/* Header Row: ID, Delay, Zone, Time */}
                    <div className="flex items-center justify-between gap-2 flex-wrap">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-sm font-bold text-slate-900">
                          {order.id}
                        </span>
                        <span
                          className={`text-xs font-semibold px-2 py-0.5 rounded-full border ${
                            isCritical
                              ? 'bg-red-50 text-red-700 border-red-200'
                              : isWarning
                              ? 'bg-amber-50 text-amber-800 border-amber-200'
                              : 'bg-emerald-50 text-emerald-800 border-emerald-200'
                          }`}
                        >
                          {isCritical
                            ? `🔴 CRÍTICO (+${order.delayMinutes} min)`
                            : isWarning
                            ? `🟡 EN RIESGO (+${order.delayMinutes} min)`
                            : '🟢 EN TIEMPO (Puntual)'}
                        </span>
                        <span className="text-xs text-slate-500">
                          Zona: <strong className="text-slate-800 font-semibold">{order.zone}</strong>
                        </span>
                      </div>

                      <div className="flex items-center gap-2 text-xs font-mono text-slate-500">
                        <span>Ingreso: {order.createdAt}</span>
                        <span>·</span>
                        <span className={order.delayMinutes > 0 ? 'text-red-700 font-semibold' : 'text-slate-600'}>
                          ETA: {order.etaEstimated}
                        </span>
                      </div>
                    </div>

                    {/* Route Line: Merchant -> Customer */}
                    <div className="flex items-center gap-2 text-xs text-slate-800">
                      <Store className="w-3.5 h-3.5 text-amber-600 shrink-0" />
                      <span className="font-semibold truncate max-w-[200px]">{order.merchant.name}</span>
                      <ArrowRight className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                      <User className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                      <span className="truncate max-w-[200px]">{order.customer.name} ({order.customer.address})</span>
                    </div>

                    {/* Operational Problem Diagnosis (Understanding what happened) */}
                    <div
                      className={`p-2.5 rounded-lg text-xs leading-relaxed ${
                        isCritical
                          ? 'bg-red-50/70 text-slate-900 border border-red-100'
                          : isWarning
                          ? 'bg-amber-50/70 text-slate-900 border border-amber-100'
                          : 'bg-slate-50 text-slate-700 border border-slate-100'
                      }`}
                    >
                      <strong className={isCritical ? 'text-red-900' : isWarning ? 'text-amber-900' : 'text-slate-900'}>
                        {isCritical ? 'Problema en Ruta: ' : isWarning ? 'Alerta Preventiva: ' : 'Diagnóstico: '}
                      </strong>
                      <span>{order.diagnosis.problemSummary}</span>
                    </div>

                    {/* Bottom Action Footer */}
                    <div className="pt-1 flex items-center justify-between gap-3 border-t border-slate-100">
                      <div className="flex items-center gap-2 text-xs text-slate-500">
                        <Bike className="w-3.5 h-3.5 text-slate-400" />
                        <span>
                          {order.courier ? (
                            <>
                              Repartidor: <strong className="text-slate-800 font-semibold">{order.courier.name}</strong>
                              <span className="text-[11px] text-slate-400 ml-1">({order.courier.vehicle})</span>
                            </>
                          ) : (
                            <span className="text-red-700 font-semibold italic">Sin repartidor asignado</span>
                          )}
                        </span>
                      </div>

                      <div className="flex items-center gap-2">
                        <button
                          onClick={(e) => {
                            e.stopPropagation();
                            onOpenResolutionModal(order);
                          }}
                          className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all shadow-xs flex items-center gap-1.5 ${
                            isCritical
                              ? 'bg-red-600 hover:bg-red-700 text-white'
                              : isWarning
                              ? 'bg-amber-600 hover:bg-amber-700 text-white'
                              : 'bg-slate-900 hover:bg-slate-800 text-white'
                          }`}
                        >
                          <ShieldAlert className="w-3.5 h-3.5" />
                          <span>Atender y Resolver</span>
                        </button>
                      </div>
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>

        {/* Right Column: Support Inspector Drawer (5 cols) */}
        <div className="xl:col-span-5 flex flex-col gap-4 sticky top-20">
          {selectedOrder ? (
            <div className="bg-white rounded-xl border border-slate-200 shadow-sm overflow-hidden flex flex-col">
              {/* Drawer Header */}
              <div className="p-4 bg-slate-50 border-b border-slate-200 flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="font-mono text-sm font-bold text-slate-900">
                    {selectedOrder.id}
                  </span>
                  <span
                    className={`text-xs font-semibold px-2 py-0.5 rounded-full border ${
                      selectedOrder.criticality === 'critical'
                        ? 'bg-red-100 text-red-800 border-red-200'
                        : selectedOrder.criticality === 'warning'
                        ? 'bg-amber-100 text-amber-900 border-amber-200'
                        : 'bg-emerald-100 text-emerald-800 border-emerald-200'
                    }`}
                  >
                    {selectedOrder.criticality === 'critical'
                      ? `Demora Crítica (+${selectedOrder.delayMinutes}m)`
                      : selectedOrder.criticality === 'warning'
                      ? `Demora (+${selectedOrder.delayMinutes}m)`
                      : 'Puntual'}
                  </span>
                </div>

                <button
                  onClick={() => onOpenResolutionModal(selectedOrder)}
                  className="px-2.5 py-1 text-xs font-bold text-amber-700 bg-amber-50 hover:bg-amber-100 rounded-md border border-amber-200 flex items-center gap-1 transition-colors"
                >
                  <ShieldAlert className="w-3.5 h-3.5" />
                  <span>Consola de Acción</span>
                </button>
              </div>

              <div className="p-5 flex flex-col gap-4">
                {/* Root Cause Banner */}
                <div className="p-3 bg-red-50/60 border border-red-200/70 rounded-lg flex flex-col gap-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider text-red-800">
                    Resumen de Incidencia en Ruta
                  </span>
                  <p className="text-xs text-slate-900 font-semibold leading-relaxed">
                    {selectedOrder.diagnosis.problemSummary}
                  </p>
                  <span className="text-[11px] text-slate-600 mt-0.5">
                    {selectedOrder.diagnosis.suggestedResolution}
                  </span>
                </div>

                {/* Privacy & Delivery Security (Legal Compliance: Acceso por perfil) */}
                <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200 flex flex-col gap-2.5">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-bold text-slate-700 uppercase tracking-wider text-[10px]">
                      Datos de contacto y entrega
                    </span>
                    <span className="text-[10px] font-semibold text-slate-500 bg-slate-200/70 px-1.5 py-0.2 rounded">
                      Acceso por perfil
                    </span>
                  </div>

                  <div className="flex items-center justify-between text-xs bg-white p-2 rounded-lg border border-slate-200">
                    <span className="text-slate-500">Contacto del cliente:</span>
                    <span className="font-mono font-semibold text-slate-900">
                      {selectedOrder.customer.phone}
                    </span>
                  </div>

                  <div className="flex items-center justify-between text-xs bg-white p-2 rounded-lg border border-slate-200">
                    <span className="text-slate-500">Medio de pago:</span>
                    <span className="font-mono text-slate-800">
                      {selectedOrder.financials.cardMasked} ({selectedOrder.financials.paymentMethod})
                    </span>
                  </div>

                  {selectedOrder.customer.pinRequired && (
                    <div className="flex items-center gap-2 p-2 bg-amber-50/70 border border-amber-200 rounded-lg text-xs text-amber-950">
                      <KeyRound className="w-4 h-4 text-amber-600 shrink-0" />
                      <span className="text-[11px]">
                        <strong>PIN de Entrega Obligatorio:</strong> El repartidor debe solicitar el código seguro en puerta.
                      </span>
                    </div>
                  )}
                </div>

                {/* Products & CLP Tariff Breakdown */}
                <div className="flex flex-col gap-2">
                  <div className="flex items-center justify-between text-xs font-semibold text-slate-700">
                    <span>Productos de la Comanda</span>
                    <span className="text-slate-500">{selectedOrder.items.length} ítems</span>
                  </div>

                  <div className="bg-slate-50 rounded-xl p-3 border border-slate-200 flex flex-col gap-2">
                    <div className="flex flex-col gap-1.5 divide-y divide-slate-100 text-xs">
                      {selectedOrder.items.map((it, idx) => (
                        <div key={idx} className="flex justify-between items-center pt-1.5 first:pt-0">
                          <span className="text-slate-800 font-medium">
                            <strong className="text-slate-900 mr-1">{it.qty}x</strong> {it.name}
                          </span>
                          <span className="font-mono text-slate-700 font-semibold tabular-nums">
                            ${it.price.toLocaleString('es-CL')} CLP
                          </span>
                        </div>
                      ))}
                    </div>

                    <div className="pt-2 border-t border-slate-200 flex flex-col gap-1 text-xs">
                      <div className="flex justify-between text-slate-500">
                        <span>Subtotal comida</span>
                        <span className="font-mono">${selectedOrder.financials.foodSubtotal.toLocaleString('es-CL')} CLP</span>
                      </div>
                      <div className="flex justify-between text-slate-500">
                        <span>Tarifa de despacho</span>
                        <span className="font-mono">${selectedOrder.financials.deliveryFee.toLocaleString('es-CL')} CLP</span>
                      </div>
                      <div className="flex justify-between text-slate-500">
                        <span>Tarifa de servicio</span>
                        <span className="font-mono">${selectedOrder.financials.serviceFee.toLocaleString('es-CL')} CLP</span>
                      </div>

                      <div className="pt-2 border-t border-slate-200 flex justify-between items-baseline font-bold text-slate-900">
                        <span>Total del pedido de ejemplo</span>
                        <span className="text-base font-mono text-amber-700">
                          ${selectedOrder.financials.totalClp.toLocaleString('es-CL')} CLP
                        </span>
                      </div>
                    </div>
                  </div>
                </div>

                {/* Primary Support Action Button */}
                <button
                  onClick={() => onOpenResolutionModal(selectedOrder)}
                  className="w-full py-2.5 rounded-xl bg-amber-600 hover:bg-amber-700 text-white font-bold text-xs shadow-xs flex items-center justify-center gap-2 transition-all active:scale-[0.99]"
                >
                  <ShieldAlert className="w-4 h-4" />
                  <span>Abrir Herramientas de Soporte y Solución</span>
                </button>
              </div>
            </div>
          ) : (
            <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-xs text-slate-500">
              Selecciona una orden de la lista para ver su diagnóstico detallado.
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
