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

function parseLocalDate(value: string): [number, number, number] | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (match === null) {
    return null;
  }
  const year = Number(match[1]);
  const month = Number(match[2]) - 1;
  const day = Number(match[3]);
  const probe = new Date(year, month, day);
  if (
    probe.getFullYear() !== year ||
    probe.getMonth() !== month ||
    probe.getDate() !== day
  ) {
    return null;
  }
  return [year, month, day];
}

export function resolveDateWindow(
  preset: AnalyticsRangePreset,
  customFrom: string,
  customTo: string,
  now: Date = new Date(),
): { from: string; to: string } | null {
  if (preset === 'custom') {
    const startParts = parseLocalDate(customFrom);
    const endParts = parseLocalDate(customTo);
    if (startParts === null || endParts === null) {
      return null;
    }
    const fromDate = new Date(startParts[0], startParts[1], startParts[2], 0, 0, 0, 0);
    const toDate = new Date(endParts[0], endParts[1], endParts[2], 23, 59, 59, 999);
    if (fromDate >= toDate) {
      return null;
    }
    const diffDays = (toDate.getTime() - fromDate.getTime()) / (1000 * 60 * 60 * 24);
    if (diffDays > MAX_WINDOW_DAYS) {
      return null;
    }
    return { from: fromDate.toISOString(), to: toDate.toISOString() };
  }

  const end = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59, 999);
  const daysBack = preset === 'today' ? 0 : preset === '7d' ? 6 : 29;
  const start = new Date(
    now.getFullYear(),
    now.getMonth(),
    now.getDate() - daysBack,
    0,
    0,
    0,
    0,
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
