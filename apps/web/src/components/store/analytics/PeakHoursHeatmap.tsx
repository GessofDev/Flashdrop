import type { PeakHourCell } from '@/api';
import { formatClp } from '@/lib/format';

import { ISO_WEEKDAY_LABELS } from './analyticsUtils';

interface PeakHoursHeatmapProps {
  cells: PeakHourCell[];
}

const HOURS = Array.from({ length: 24 }, (_, hour) => hour);
const WEEKDAYS = [1, 2, 3, 4, 5, 6, 7];

function intensityClass(count: number, maxCount: number): string {
  if (count <= 0 || maxCount <= 0) {
    return 'bg-surface-hover';
  }
  const ratio = count / maxCount;
  if (ratio >= 0.75) {
    return 'bg-primary text-white';
  }
  if (ratio >= 0.5) {
    return 'bg-primary/70 text-white';
  }
  if (ratio >= 0.25) {
    return 'bg-primary/40 text-foreground';
  }
  return 'bg-primary/20 text-foreground';
}

export function PeakHoursHeatmap({ cells }: PeakHoursHeatmapProps) {
  const byKey = new Map<string, PeakHourCell>();
  let maxCount = 0;

  for (const cell of cells) {
    byKey.set(`${cell.weekday}-${cell.hour}`, cell);
    if (cell.orderCount > maxCount) {
      maxCount = cell.orderCount;
    }
  }

  if (cells.length === 0) {
    return (
      <div className="rounded-container border border-dashed border-border bg-canvas p-6 text-center text-sm text-foreground-secondary">
        No hay pedidos en este período para calcular horas y días pico.
      </div>
    );
  }

  return (
    <div className="overflow-x-auto">
      <div
        role="grid"
        aria-label="Mapa de calor de horas y días pico"
        className="min-w-[680px] space-y-1"
      >
        <div className="grid grid-cols-[44px_repeat(24,minmax(0,1fr))] gap-1 text-[10px] text-foreground-muted">
          <span />
          {HOURS.map((hour) => (
            <span key={hour} className="text-center font-mono">
              {String(hour).padStart(2, '0')}
            </span>
          ))}
        </div>

        {WEEKDAYS.map((weekday) => (
          <div
            key={weekday}
            role="row"
            className="grid grid-cols-[44px_repeat(24,minmax(0,1fr))] items-center gap-1"
          >
            <span className="text-xs font-semibold text-foreground-secondary">
              {ISO_WEEKDAY_LABELS[weekday]}
            </span>
            {HOURS.map((hour) => {
              const cell = byKey.get(`${weekday}-${hour}`);
              const count = cell?.orderCount ?? 0;
              const revenue = cell?.revenue ?? 0;
              const label = `${ISO_WEEKDAY_LABELS[weekday]} ${String(hour).padStart(2, '0')}:00 — ${count} pedidos (${formatClp(revenue)})`;
              return (
                <div
                  key={hour}
                  role="gridcell"
                  title={label}
                  aria-label={label}
                  className={`flex h-7 items-center justify-center rounded text-[10px] font-semibold nums-tabular ${intensityClass(count, maxCount)}`}
                >
                  {count > 0 ? count : ''}
                </div>
              );
            })}
          </div>
        ))}
      </div>
    </div>
  );
}
