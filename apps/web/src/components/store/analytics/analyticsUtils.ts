import type { StatsExportDataset, StatsGroupBy } from '@/api';

export type AnalyticsRangePreset = 'today' | '7d' | '30d' | 'custom';
export type AnalyticsTab = 'overview' | 'operations' | 'zones' | 'quality';

export const MAX_WINDOW_DAYS = 92;

export const RANGE_PRESETS: ReadonlyArray<{ value: AnalyticsRangePreset; label: string }> = [
  { value: 'today', label: 'Día' },
  { value: '7d', label: 'Semana' },
  { value: '30d', label: 'Mes' },
  { value: 'custom', label: 'Personalizado' },
];

export const GROUP_BY_OPTIONS: ReadonlyArray<{ value: StatsGroupBy; label: string }> = [
  { value: 'day', label: 'Día' },
  { value: 'week', label: 'Semana' },
  { value: 'month', label: 'Mes' },
];

export const TAB_OPTIONS: ReadonlyArray<{ value: AnalyticsTab; label: string }> = [
  { value: 'overview', label: 'Resumen' },
  { value: 'operations', label: 'Operación' },
  { value: 'zones', label: 'Clientes y zonas' },
  { value: 'quality', label: 'Calidad y soporte' },
];

export const EXPORT_DATASETS: ReadonlyArray<{ value: StatsExportDataset; label: string }> = [
  { value: 'orders', label: 'Pedidos (.csv)' },
  { value: 'products', label: 'Productos (.csv)' },
  { value: 'refunds', label: 'Reembolsos (.csv)' },
  { value: 'tickets', label: 'Incidencias (.csv)' },
];

export const ISO_WEEKDAY_LABELS: Readonly<Record<number, string>> = {
  1: 'Lun',
  2: 'Mar',
  3: 'Mié',
  4: 'Jue',
  5: 'Vie',
  6: 'Sáb',
  7: 'Dom',
};

export function toDateInputValue(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function resolveDateWindow(
  preset: AnalyticsRangePreset,
  customFrom: string,
  customTo: string,
  now: Date = new Date(),
): { from: string; to: string } | null {
  if (preset === 'custom') {
    if (!customFrom || !customTo) {
      return null;
    }
    const fromDate = new Date(`${customFrom}T00:00:00Z`);
    const toDate = new Date(`${customTo}T23:59:59Z`);
    if (Number.isNaN(fromDate.getTime()) || Number.isNaN(toDate.getTime()) || fromDate >= toDate) {
      return null;
    }
    const diffDays = (toDate.getTime() - fromDate.getTime()) / (1000 * 60 * 60 * 24);
    if (diffDays > MAX_WINDOW_DAYS) {
      return null;
    }
    return { from: fromDate.toISOString(), to: toDate.toISOString() };
  }

  const end = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate(), 23, 59, 59));
  const daysBack = preset === 'today' ? 0 : preset === '7d' ? 6 : 29;
  const start = new Date(
    Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate() - daysBack, 0, 0, 0),
  );
  return { from: start.toISOString(), to: end.toISOString() };
}

export function formatDuration(seconds: number | null): string {
  if (seconds === null || !Number.isFinite(seconds)) {
    return '—';
  }
  const rounded = Math.round(seconds);
  if (rounded < 60) {
    return `${rounded} s`;
  }
  const minutes = Math.floor(rounded / 60);
  const remSeconds = rounded % 60;
  if (minutes < 60) {
    return remSeconds === 0 ? `${minutes} min` : `${minutes}m ${remSeconds}s`;
  }
  const hours = Math.floor(minutes / 60);
  const remMinutes = minutes % 60;
  return `${hours}h ${remMinutes}m`;
}

export function formatPercent(rate: number): string {
  return `${(rate * 100).toFixed(1)}%`;
}
