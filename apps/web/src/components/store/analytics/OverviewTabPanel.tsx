import type { SalesSummaryResponse, StatsOverviewResponse } from '@/api';
import { formatClp } from '@/lib/format';

import { PeriodBarsChart } from './PeriodBarsChart';
import { SimpleBarList } from './SimpleBarList';

interface OverviewTabPanelProps {
  overview: StatsOverviewResponse | null;
  summary: SalesSummaryResponse | null;
}

function mapToItems(record: Record<string, number>) {
  return Object.entries(record)
    .sort((a, b) => b[1] - a[1])
    .map(([label, value]) => ({ label, value }));
}

export function OverviewTabPanel({ overview, summary }: OverviewTabPanelProps) {
  const totalOrders = overview?.totalOrders ?? summary?.totalOrders ?? 0;
  const totalRevenue = overview?.totalRevenue ?? summary?.totalRevenue ?? 0;
  const averageTicket =
    summary?.averageTicket ?? (totalOrders > 0 ? Math.round(totalRevenue / totalOrders) : 0);
  const refundedAmount = overview?.refunds.totalAmount ?? 0;
  const topProducts = summary?.topProducts ?? [];

  const periodData = (overview?.byPeriod ?? []).map((point) => ({
    label: point.period.slice(5),
    value: point.orderCount,
    displayValue: `${point.orderCount}`,
    secondary: formatClp(point.revenue),
  }));

  return (
    <div className="flex flex-col gap-6">
      <section
        aria-label="Métricas principales"
        className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4"
      >
        <div
          role="region"
          aria-label="Métrica de ingresos"
          className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card"
        >
          <span className="label-code text-xs text-foreground-muted">Ingresos totales</span>
          <span className="nums-tabular font-display text-2xl font-bold text-primary">
            {formatClp(totalRevenue)}
          </span>
          <span className="text-xs text-foreground-secondary">Pedidos entregados</span>
        </div>

        <div
          role="region"
          aria-label="Métrica de pedidos"
          className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card"
        >
          <span className="label-code text-xs text-foreground-muted">Pedidos</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {totalOrders}
          </span>
          <span className="text-xs text-foreground-secondary">En el rango seleccionado</span>
        </div>

        <div
          role="region"
          aria-label="Métrica de ticket promedio"
          className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card"
        >
          <span className="label-code text-xs text-foreground-muted">Ticket promedio</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {formatClp(averageTicket)}
          </span>
          <span className="text-xs text-foreground-secondary">Promedio por pedido entregado</span>
        </div>

        <div
          role="region"
          aria-label="Métrica de reembolsos"
          className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card"
        >
          <span className="label-code text-xs text-foreground-muted">Total reembolsado</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {formatClp(refundedAmount)}
          </span>
          <span className="text-xs text-foreground-secondary">Solo reembolsos completados</span>
        </div>
      </section>

      {overview !== null ? (
        <section className="rounded-container border border-border bg-surface p-5 shadow-card">
          <h2 className="font-display text-lg font-bold text-foreground">Pedidos por período</h2>
          <p className="mb-3 text-xs text-foreground-secondary">
            Volumen total y facturación de entregados agrupados por {overview.groupBy}.
          </p>
          <PeriodBarsChart
            data={periodData}
            ariaLabel="Gráfico de pedidos por período"
            emptyMessage="No hay pedidos en este período."
          />
        </section>
      ) : null}

      {overview !== null ? (
        <div className="grid gap-4 lg:grid-cols-2">
          <section className="rounded-container border border-border bg-surface p-5 shadow-card">
            <h2 className="font-display text-lg font-bold text-foreground">Pedidos por estado</h2>
            <p className="mb-4 text-xs text-foreground-secondary">
              Distribución de todos los pedidos creados en el rango.
            </p>
            <SimpleBarList
              items={mapToItems(overview.byStatus)}
              emptyMessage="Sin pedidos registrados en este rango."
            />
          </section>

          <section className="rounded-container border border-border bg-surface p-5 shadow-card">
            <h2 className="font-display text-lg font-bold text-foreground">Detalle de reembolsos</h2>
            <p className="mb-4 text-xs text-foreground-secondary">
              Conteo por motivo y estado (el monto total considera solo HECHO).
            </p>
            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-foreground-muted">
                  Por estado
                </h3>
                <SimpleBarList
                  items={mapToItems(overview.refunds.countByStatus)}
                  emptyMessage="Sin reembolsos."
                />
              </div>
              <div>
                <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-foreground-muted">
                  Por motivo
                </h3>
                <SimpleBarList
                  items={mapToItems(overview.refunds.countByReason)}
                  emptyMessage="Sin reembolsos."
                />
              </div>
            </div>
          </section>
        </div>
      ) : null}

      <section
        role="region"
        aria-label="Productos más vendidos"
        className="flex flex-col gap-4 rounded-container border border-border bg-surface p-5 shadow-card"
      >
        <div className="flex items-center justify-between gap-2 border-b border-border pb-4">
          <div>
            <h2 className="font-display text-lg font-bold text-foreground">
              Productos más vendidos
            </h2>
            <p className="text-xs text-foreground-secondary">
              Top productos ordenados por cantidad e ingresos.
            </p>
          </div>
          <span className="nums-tabular text-sm font-semibold text-foreground-muted">
            {topProducts.length} productos
          </span>
        </div>

        {topProducts.length === 0 ? (
          <div className="rounded-container border border-dashed border-border bg-canvas p-8 text-center">
            <p className="font-display font-bold text-foreground">
              No hay ventas registradas en este período
            </p>
            <p className="mt-1 text-sm text-foreground-secondary">
              Las ventas aparecerán aquí una vez que los pedidos hayan sido entregados.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-border text-xs text-foreground-muted">
                  <th className="py-2.5 pr-4 font-semibold">#</th>
                  <th className="py-2.5 px-4 font-semibold">Producto</th>
                  <th className="py-2.5 px-4 text-right font-semibold">Unidades</th>
                  <th className="py-2.5 pl-4 text-right font-semibold">Ingresos</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {topProducts.map((product, index) => (
                  <tr key={product.productId} className="hover:bg-surface-hover/50">
                    <td className="py-3 pr-4 font-mono text-xs text-foreground-muted">
                      #{index + 1}
                    </td>
                    <td className="py-3 px-4 font-medium text-foreground">
                      {product.productName}
                    </td>
                    <td className="nums-tabular py-3 px-4 text-right text-foreground-secondary">
                      {product.quantitySold} un.
                    </td>
                    <td className="nums-tabular py-3 pl-4 text-right font-semibold text-foreground">
                      {formatClp(product.revenue)}
                    </td>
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
