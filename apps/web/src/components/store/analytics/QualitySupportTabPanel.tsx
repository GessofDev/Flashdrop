import type {
  RestaurantPauseEventItem,
  SupportTicketsStatsResponse,
  TargetRatingTrendResponse,
} from '@/api';
import { formatOrderDate } from '@/lib/format';

import { formatDuration } from './analyticsUtils';
import { PeriodBarsChart } from './PeriodBarsChart';
import { SimpleBarList } from './SimpleBarList';

interface QualitySupportTabPanelProps {
  ratingTrend: TargetRatingTrendResponse;
  tickets: SupportTicketsStatsResponse;
  pauseEvents: RestaurantPauseEventItem[];
}

function mapToItems(record: Record<string, number>) {
  return Object.entries(record)
    .sort((a, b) => b[1] - a[1])
    .map(([label, value]) => ({ label, value }));
}

export function QualitySupportTabPanel({
  ratingTrend,
  tickets,
  pauseEvents,
}: QualitySupportTabPanelProps) {
  const starItems = [5, 4, 3, 2, 1].map((stars) => ({
    label: `${stars} ★`,
    value: ratingTrend.distribution[String(stars)] ?? 0,
  }));

  const trendBars = ratingTrend.series.map((point) => ({
    label: point.period,
    value: point.average,
    displayValue: point.average.toFixed(1),
    secondary: `${point.count} reseñas`,
  }));

  return (
    <div className="flex flex-col gap-6">
      <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Rating promedio</span>
          <span className="nums-tabular font-display text-2xl font-bold text-primary">
            {ratingTrend.total > 0 ? `${ratingTrend.average.toFixed(2)} ★` : '—'}
          </span>
          <span className="text-xs text-foreground-secondary">
            Sobre {ratingTrend.total} reseñas publicadas
          </span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Incidencias vinculadas</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {tickets.total}
          </span>
          <span className="text-xs text-foreground-secondary">
            Alcance: solo con pedido asociado
          </span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Resolución promedio</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {formatDuration(tickets.avgResolutionSeconds)}
          </span>
          <span className="text-xs text-foreground-secondary">Tickets resueltos en el rango</span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Pausas y reanudaciones</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {pauseEvents.length}
          </span>
          <span className="text-xs text-foreground-secondary">Eventos registrados en el rango</span>
        </div>
      </section>

      <div className="grid gap-4 lg:grid-cols-2">
        <section className="rounded-container border border-border bg-surface p-5 shadow-card">
          <h2 className="font-display text-lg font-bold text-foreground">Evolución del rating</h2>
          <p className="mb-3 text-xs text-foreground-secondary">
            Promedio de calificaciones publicadas por {ratingTrend.groupBy}.
          </p>
          <PeriodBarsChart
            data={trendBars}
            ariaLabel="Gráfico de evolución del rating"
            emptyMessage="No hay reseñas publicadas en este período."
          />
        </section>

        <section className="rounded-container border border-border bg-surface p-5 shadow-card">
          <h2 className="font-display text-lg font-bold text-foreground">
            Distribución de estrellas
          </h2>
          <p className="mb-4 text-xs text-foreground-secondary">
            Cantidad de calificaciones por puntuación (1 a 5).
          </p>
          <SimpleBarList
            items={starItems}
            emptyMessage="No hay reseñas publicadas en este período."
          />
        </section>
      </div>

      <section className="rounded-container border border-border bg-surface p-5 shadow-card">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="font-display text-lg font-bold text-foreground">
              Incidencias de soporte
            </h2>
            <p className="text-xs text-foreground-secondary">
              Tickets asociados a pedidos de la tienda en el período seleccionado.
            </p>
          </div>
          <span className="rounded-full bg-surface-hover px-2.5 py-1 font-mono text-[10px] font-semibold text-foreground-secondary">
            {tickets.scope}
          </span>
        </div>

        <div className="grid gap-4 md:grid-cols-3">
          <div>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-foreground-muted">
              Por estado
            </h3>
            <SimpleBarList items={mapToItems(tickets.byStatus)} emptyMessage="Sin incidencias." />
          </div>
          <div>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-foreground-muted">
              Por categoría
            </h3>
            <SimpleBarList
              items={mapToItems(tickets.byCategory)}
              emptyMessage="Sin incidencias."
            />
          </div>
          <div>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-foreground-muted">
              Por prioridad
            </h3>
            <SimpleBarList
              items={mapToItems(tickets.byPriority)}
              emptyMessage="Sin incidencias."
            />
          </div>
        </div>
      </section>

      <section className="rounded-container border border-border bg-surface p-5 shadow-card">
        <h2 className="font-display text-lg font-bold text-foreground">
          Historial de pausas del local
        </h2>
        <p className="mb-4 text-xs text-foreground-secondary">
          Eventos de pausa y reanudación registrados en este período.
        </p>

        {pauseEvents.length === 0 ? (
          <p className="rounded-container border border-dashed border-border bg-canvas p-6 text-center text-sm text-foreground-secondary">
            No se registraron pausas en este período.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-border text-xs text-foreground-muted">
                  <th className="py-2.5 pr-4 font-semibold">Acción</th>
                  <th className="py-2.5 px-4 font-semibold">Fecha</th>
                  <th className="py-2.5 px-4 font-semibold">Duración</th>
                  <th className="py-2.5 pl-4 font-semibold">Motivo</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {pauseEvents.map((event) => (
                  <tr key={`${event.occurredAt}-${event.action}`} className="hover:bg-surface-hover/50">
                    <td className="py-3 pr-4 font-semibold text-foreground">{event.action}</td>
                    <td className="py-3 px-4 text-xs text-foreground-secondary">
                      {formatOrderDate(event.occurredAt)}
                    </td>
                    <td className="py-3 px-4 text-xs text-foreground-secondary">
                      {event.duration ?? '—'}
                    </td>
                    <td className="py-3 pl-4 text-foreground">{event.reason}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
