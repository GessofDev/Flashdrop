import type { OperationsStatsResponse, PeakHoursResponse } from '@/api';
import { formatOrderDate } from '@/lib/format';

import { formatDuration, formatPercent } from './analyticsUtils';
import { PeakHoursHeatmap } from './PeakHoursHeatmap';
import { SimpleBarList } from './SimpleBarList';

interface OperationsTabPanelProps {
  operations: OperationsStatsResponse;
  peakHours: PeakHoursResponse;
}

export function OperationsTabPanel({ operations, peakHours }: OperationsTabPanelProps) {
  const actorItems = Object.entries(operations.transitionsByActorRole)
    .sort((a, b) => b[1] - a[1])
    .map(([label, value]) => ({ label, value }));

  return (
    <div className="flex flex-col gap-6">
      <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Tiempo de aceptación</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {formatDuration(operations.avgAcceptanceSeconds)}
          </span>
          <span className="text-xs text-foreground-secondary">Promedio desde creación</span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Vencidos sin respuesta</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {operations.storeResponseExpiredCount}
          </span>
          <span className="text-xs text-foreground-secondary">
            Tasa: {formatPercent(operations.storeResponseExpiredRate)}
          </span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Espera de repartidor</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {formatDuration(operations.avgCourierWaitSeconds)}
          </span>
          <span className="text-xs text-foreground-secondary">Desde listo para retiro</span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Timeouts sin repartidor</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {operations.courierTimeoutCount}
          </span>
          <span className="text-xs text-foreground-secondary">Excluye pedidos en plazo</span>
        </div>
      </section>

      {operations.ordersWithoutHistoryCount > 0 ? (
        <div
          role="status"
          className="rounded-container border border-amber-300/60 bg-amber-50 px-4 py-3 text-sm text-amber-900"
        >
          {operations.ordersWithoutHistoryCount} pedidos de este rango no tienen historial de
          transiciones (anteriores al registro de estados V19).
          {operations.historyCoverageFrom !== null ? (
            <span className="ml-1 font-semibold">
              Cobertura detectada desde {formatOrderDate(operations.historyCoverageFrom)}.
            </span>
          ) : null}
        </div>
      ) : null}

      <section className="rounded-container border border-border bg-surface p-5 shadow-card">
        <h2 className="font-display text-lg font-bold text-foreground">Horas y días pico</h2>
        <p className="mb-4 text-xs text-foreground-secondary">
          Distribución de pedidos por día y hora ({peakHours.timezone}).
        </p>
        <PeakHoursHeatmap cells={peakHours.cells} />
      </section>

      <div className="grid gap-4 lg:grid-cols-2">
        <section className="rounded-container border border-border bg-surface p-5 shadow-card">
          <h2 className="font-display text-lg font-bold text-foreground">Duración por etapa</h2>
          <p className="mb-4 text-xs text-foreground-secondary">
            Tiempo promedio entre cambios consecutivos de estado.
          </p>
          {operations.stageDurations.length === 0 ? (
            <p className="rounded-container border border-dashed border-border bg-canvas p-4 text-center text-sm text-foreground-secondary">
              Sin transiciones registradas en este período.
            </p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-border text-xs text-foreground-muted">
                    <th className="py-2 pr-3 font-semibold">Etapa</th>
                    <th className="py-2 px-3 text-right font-semibold">Promedio</th>
                    <th className="py-2 pl-3 text-right font-semibold">Muestras</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {operations.stageDurations.map((stage) => (
                    <tr key={`${stage.fromStatus}->${stage.toStatus}`}>
                      <td className="py-2.5 pr-3 text-xs text-foreground">
                        {stage.fromStatus} → {stage.toStatus}
                      </td>
                      <td className="nums-tabular py-2.5 px-3 text-right font-semibold text-foreground">
                        {formatDuration(stage.avgSeconds)}
                      </td>
                      <td className="nums-tabular py-2.5 pl-3 text-right text-foreground-secondary">
                        {stage.sampleCount}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>

        <section className="rounded-container border border-border bg-surface p-5 shadow-card">
          <h2 className="font-display text-lg font-bold text-foreground">
            Cambios de estado por actor
          </h2>
          <p className="mb-4 text-xs text-foreground-secondary">
            Cantidad de transiciones ejecutadas por cada rol o sistema.
          </p>
          <SimpleBarList
            items={actorItems}
            emptyMessage="Sin transiciones registradas en este período."
          />
        </section>
      </div>
    </div>
  );
}
