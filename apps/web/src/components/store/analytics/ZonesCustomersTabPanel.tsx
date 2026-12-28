import type { ZonesAndCustomersResponse } from '@/api';

interface ZonesCustomersTabPanelProps {
  data: ZonesAndCustomersResponse;
}

export function ZonesCustomersTabPanel({ data }: ZonesCustomersTabPanelProps) {
  const totalClients = data.newCustomers + data.returningCustomers;

  return (
    <div className="flex flex-col gap-6">
      <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Clientes nuevos</span>
          <span className="nums-tabular font-display text-2xl font-bold text-primary">
            {data.newCustomers}
          </span>
          <span className="text-xs text-foreground-secondary">Sin pedidos previos al rango</span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Clientes recurrentes</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {data.returningCustomers}
          </span>
          <span className="text-xs text-foreground-secondary">
            {totalClients > 0
              ? `${Math.round((data.returningCustomers / totalClients) * 100)}% del total de clientes`
              : 'Sin clientes en el período'}
          </span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Distancia promedio</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {data.avgDistanceKm !== null ? `${data.avgDistanceKm.toFixed(2)} km` : '—'}
          </span>
          <span className="text-xs text-foreground-secondary">Promedio de entregas en el rango</span>
        </div>

        <div className="flex flex-col gap-2 rounded-container border border-border bg-surface p-5 shadow-card">
          <span className="label-code text-xs text-foreground-muted">Comunas atendidas</span>
          <span className="nums-tabular font-display text-2xl font-bold text-foreground">
            {data.byCommune.length}
          </span>
          <span className="text-xs text-foreground-secondary">Sobre {data.totalOrders} pedidos</span>
        </div>
      </section>

      <section className="rounded-container border border-border bg-surface p-5 shadow-card">
        <h2 className="font-display text-lg font-bold text-foreground">Pedidos por comuna</h2>
        <p className="mb-4 text-xs text-foreground-secondary">
          Ordenados por volumen de pedidos en el período seleccionado.
        </p>

        {data.byCommune.length === 0 ? (
          <p className="rounded-container border border-dashed border-border bg-canvas p-6 text-center text-sm text-foreground-secondary">
            No hay pedidos registrados en este período.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-border text-xs text-foreground-muted">
                  <th className="py-2.5 pr-4 font-semibold">Comuna</th>
                  <th className="py-2.5 px-4 text-right font-semibold">Pedidos</th>
                  <th className="py-2.5 px-4 text-right font-semibold">Distancia prom.</th>
                  <th className="py-2.5 pl-4 text-right font-semibold">Tiempo est. prom.</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {data.byCommune.map((row) => (
                  <tr key={row.commune} className="hover:bg-surface-hover/50">
                    <td className="py-3 pr-4 font-medium text-foreground">
                      {row.commune === 'UNSPECIFIED' ? 'Sin comuna especificada' : row.commune}
                    </td>
                    <td className="nums-tabular py-3 px-4 text-right font-semibold text-foreground">
                      {row.orderCount}
                    </td>
                    <td className="nums-tabular py-3 px-4 text-right text-foreground-secondary">
                      {row.avgDistanceKm !== null ? `${row.avgDistanceKm.toFixed(2)} km` : '—'}
                    </td>
                    <td className="nums-tabular py-3 pl-4 text-right text-foreground-secondary">
                      {row.avgEstimatedMinutes !== null
                        ? `${Math.round(row.avgEstimatedMinutes)} min`
                        : '—'}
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
