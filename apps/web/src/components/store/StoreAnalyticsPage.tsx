import { useEffect, useMemo, useState } from 'react';

import { asApiError, ordersApi, ordersStatsApi, reviewsApi, storeCatalogApi } from '@/api';
import type {
  ApiError,
  OperationsStatsResponse,
  PeakHoursResponse,
  RestaurantPauseEventItem,
  SalesRange,
  SalesSummaryResponse,
  StatsExportDataset,
  StatsGroupBy,
  StatsOverviewResponse,
  SupportTicketsStatsResponse,
  TargetRatingTrendResponse,
  ZonesAndCustomersResponse,
} from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { Skeleton } from '@/components/ui';

import {
  EXPORT_DATASETS,
  GROUP_BY_OPTIONS,
  MAX_WINDOW_DAYS,
  RANGE_PRESETS,
  resolveDateWindow,
  TAB_OPTIONS,
  toDateInputValue,
} from './analytics/analyticsUtils';
import type { AnalyticsRangePreset, AnalyticsTab } from './analytics/analyticsUtils';
import { OperationsTabPanel } from './analytics/OperationsTabPanel';
import { OverviewTabPanel } from './analytics/OverviewTabPanel';
import { QualitySupportTabPanel } from './analytics/QualitySupportTabPanel';
import { ZonesCustomersTabPanel } from './analytics/ZonesCustomersTabPanel';
import { useStoreContext } from './StoreContext';

function presetToSalesRange(preset: AnalyticsRangePreset): SalesRange {
  if (preset === 'today') {
    return 'day';
  }
  if (preset === '7d') {
    return 'week';
  }
  return 'month';
}

/**
 * Store sales and operations analytics backed by `orders-service`,
 * `reviews-service`, and `catalog-service` with lazy-loaded tabs and CSV exports.
 */
export function StoreAnalyticsPage() {
  const { selectedStoreId } = useStoreContext();
  const [activeTab, setActiveTab] = useState<AnalyticsTab>('overview');
  const [preset, setPreset] = useState<AnalyticsRangePreset>('7d');
  const [groupBy, setGroupBy] = useState<StatsGroupBy>('day');

  const todayStr = useMemo(() => toDateInputValue(new Date()), []);
  const weekAgoStr = useMemo(() => {
    const d = new Date();
    d.setDate(d.getDate() - 6);
    return toDateInputValue(d);
  }, []);
  const [customFrom, setCustomFrom] = useState(weekAgoStr);
  const [customTo, setCustomTo] = useState(todayStr);

  const [exportOpen, setExportOpen] = useState(false);
  const [exporting, setExporting] = useState<StatsExportDataset | null>(null);
  const [exportError, setExportError] = useState<ApiError | null>(null);

  const [reloadToken, setReloadToken] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ApiError | null>(null);

  const [summary, setSummary] = useState<SalesSummaryResponse | null>(null);
  const [overview, setOverview] = useState<StatsOverviewResponse | null>(null);
  const [operations, setOperations] = useState<OperationsStatsResponse | null>(null);
  const [peakHours, setPeakHours] = useState<PeakHoursResponse | null>(null);
  const [zones, setZones] = useState<ZonesAndCustomersResponse | null>(null);
  const [ratingTrend, setRatingTrend] = useState<TargetRatingTrendResponse | null>(null);
  const [tickets, setTickets] = useState<SupportTicketsStatsResponse | null>(null);
  const [pauseEvents, setPauseEvents] = useState<RestaurantPauseEventItem[] | null>(null);

  const dateWindow = useMemo(
    () => resolveDateWindow(preset, customFrom, customTo),
    [preset, customFrom, customTo],
  );
  const salesRange = presetToSalesRange(preset);

  // Clear all cached tab states whenever the selected store changes so metrics
  // from a previous store can never be shown alongside new data or errors.
  useEffect(() => {
    setSummary(null);
    setOverview(null);
    setOperations(null);
    setPeakHours(null);
    setZones(null);
    setRatingTrend(null);
    setTickets(null);
    setPauseEvents(null);
    setError(null);
  }, [selectedStoreId]);

  useEffect(() => {
    if (dateWindow === null) {
      setLoading(false);
      return;
    }

    let active = true;
    setLoading(true);
    setError(null);

    const clearActiveTabState = () => {
      if (activeTab === 'overview') {
        setSummary(null);
        setOverview(null);
      } else if (activeTab === 'operations') {
        setOperations(null);
        setPeakHours(null);
      } else if (activeTab === 'zones') {
        setZones(null);
      } else {
        setRatingTrend(null);
        setTickets(null);
        setPauseEvents(null);
      }
    };

    const loadTab = async () => {
      if (activeTab === 'overview') {
        const useCustomSummary = preset === 'custom' && selectedStoreId !== null;
        const [summaryData, overviewData] = await Promise.all([
          useCustomSummary
            ? ordersStatsApi.getSalesSummary(selectedStoreId, {
                from: dateWindow.from,
                to: dateWindow.to,
              })
            : ordersApi.getStoreSummary(selectedStoreId ?? undefined, salesRange),
          selectedStoreId !== null
            ? ordersStatsApi.getOverview(selectedStoreId, {
                from: dateWindow.from,
                to: dateWindow.to,
                groupBy,
              })
            : Promise.resolve(null),
        ]);
        if (active) {
          setSummary(summaryData);
          setOverview(overviewData);
        }
        return;
      }

      if (selectedStoreId === null) {
        clearActiveTabState();
        return;
      }

      if (activeTab === 'operations') {
        const [opsData, peakData] = await Promise.all([
          ordersStatsApi.getOperations(selectedStoreId, {
            from: dateWindow.from,
            to: dateWindow.to,
          }),
          ordersStatsApi.getPeakHours(selectedStoreId, {
            from: dateWindow.from,
            to: dateWindow.to,
          }),
        ]);
        if (active) {
          setOperations(opsData);
          setPeakHours(peakData);
        }
        return;
      }

      if (activeTab === 'zones') {
        const zonesData = await ordersStatsApi.getZonesAndCustomers(selectedStoreId, {
          from: dateWindow.from,
          to: dateWindow.to,
        });
        if (active) {
          setZones(zonesData);
        }
        return;
      }

      const [trendData, ticketsData, pausesData] = await Promise.all([
        reviewsApi.getRatingTrend('TIENDA', selectedStoreId, {
          from: dateWindow.from,
          to: dateWindow.to,
          groupBy,
        }),
        ordersStatsApi.getSupportTickets(selectedStoreId, {
          from: dateWindow.from,
          to: dateWindow.to,
        }),
        storeCatalogApi.getPauseEvents(selectedStoreId, {
          from: dateWindow.from,
          to: dateWindow.to,
        }),
      ]);
      if (active) {
        setRatingTrend(trendData);
        setTickets(ticketsData);
        setPauseEvents(pausesData);
      }
    };

    loadTab()
      .then(() => {
        if (active) {
          setLoading(false);
        }
      })
      .catch((cause: unknown) => {
        if (active) {
          clearActiveTabState();
          setError(asApiError(cause));
          setLoading(false);
        }
      });

    return () => {
      active = false;
    };
  }, [activeTab, dateWindow, groupBy, preset, reloadToken, salesRange, selectedStoreId]);

  const handleExport = async (dataset: StatsExportDataset) => {
    if (selectedStoreId === null || dateWindow === null) {
      return;
    }
    setExportOpen(false);
    setExporting(dataset);
    setExportError(null);
    try {
      await ordersStatsApi.downloadExportCsv(selectedStoreId, dataset, {
        from: dateWindow.from,
        to: dateWindow.to,
      });
    } catch (cause: unknown) {
      setExportError(asApiError(cause));
    } finally {
      setExporting(null);
    }
  };

  return (
    <div className="mx-auto w-full max-w-app px-4 py-6 md:px-8">
      <header className="mb-6 flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
        <div className="flex flex-col gap-1">
          <p className="label-code text-xs text-primary">Mi Tienda</p>
          <h1 className="font-display text-2xl font-bold text-foreground">Analíticas de ventas</h1>
          <p className="text-sm text-foreground-secondary">
            Indicadores de ventas, operación, clientes, reputación y descargas CSV.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div
            role="group"
            aria-label="Rango de tiempo"
            className="flex items-center gap-1 rounded-container bg-surface-hover p-1"
          >
            {RANGE_PRESETS.map((option) => (
              <button
                key={option.value}
                type="button"
                aria-pressed={preset === option.value}
                onClick={() => setPreset(option.value)}
                className={`rounded-control px-3 py-1.5 text-sm font-semibold transition-colors ${
                  preset === option.value
                    ? 'bg-primary text-white shadow-card'
                    : 'text-foreground-secondary hover:bg-surface hover:text-foreground'
                }`}
              >
                {option.label}
              </button>
            ))}
          </div>

          <select
            aria-label="Agrupación temporal"
            value={groupBy}
            onChange={(e) => setGroupBy(e.target.value as StatsGroupBy)}
            className="rounded-control border border-border bg-surface px-3 py-1.5 text-sm font-medium text-foreground"
          >
            {GROUP_BY_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                Por {option.label.toLowerCase()}
              </option>
            ))}
          </select>

          <div className="relative">
            <button
              type="button"
              disabled={selectedStoreId === null || dateWindow === null || exporting !== null}
              aria-expanded={exportOpen}
              onClick={() => setExportOpen((open) => !open)}
              className="rounded-control border border-border bg-surface px-3 py-1.5 text-sm font-semibold text-foreground hover:bg-surface-hover disabled:cursor-not-allowed disabled:opacity-50"
            >
              {exporting !== null ? 'Exportando…' : 'Exportar CSV'}
            </button>

            {exportOpen ? (
              <div
                role="menu"
                aria-label="Exportar reportes CSV"
                className="absolute right-0 z-20 mt-1 w-48 rounded-container border border-border bg-surface p-1 shadow-card"
              >
                {EXPORT_DATASETS.map((item) => (
                  <button
                    key={item.value}
                    type="button"
                    role="menuitem"
                    onClick={() => {
                      void handleExport(item.value);
                    }}
                    className="block w-full rounded-control px-3 py-2 text-left text-sm text-foreground hover:bg-surface-hover"
                  >
                    {item.label}
                  </button>
                ))}
              </div>
            ) : null}
          </div>
        </div>
      </header>

      {preset === 'custom' ? (
        <div className="mb-4 flex flex-wrap items-end gap-3 rounded-container border border-border bg-surface p-4">
          <label className="flex flex-col gap-1 text-xs font-semibold text-foreground-secondary">
            Desde
            <input
              type="date"
              value={customFrom}
              max={customTo}
              onChange={(e) => setCustomFrom(e.target.value)}
              className="rounded-control border border-border bg-canvas px-2.5 py-1.5 text-sm text-foreground"
            />
          </label>
          <label className="flex flex-col gap-1 text-xs font-semibold text-foreground-secondary">
            Hasta
            <input
              type="date"
              value={customTo}
              min={customFrom}
              onChange={(e) => setCustomTo(e.target.value)}
              className="rounded-control border border-border bg-canvas px-2.5 py-1.5 text-sm text-foreground"
            />
          </label>
          {dateWindow === null ? (
            <p className="text-xs font-medium text-red-600">
              Selecciona un rango válido de hasta {MAX_WINDOW_DAYS} días.
            </p>
          ) : null}
        </div>
      ) : null}

      <nav
        role="tablist"
        aria-label="Secciones de analíticas"
        className="mb-6 flex flex-wrap gap-1 border-b border-border"
      >
        {TAB_OPTIONS.map((tab) => {
          const isActive = activeTab === tab.value;
          return (
            <button
              key={tab.value}
              type="button"
              role="tab"
              aria-selected={isActive}
              onClick={() => setActiveTab(tab.value)}
              className={`border-b-2 px-4 py-2.5 text-sm font-semibold transition-colors ${
                isActive
                  ? 'border-primary text-primary'
                  : 'border-transparent text-foreground-secondary hover:text-foreground'
              }`}
            >
              {tab.label}
            </button>
          );
        })}
      </nav>

      {exportError !== null ? (
        <div className="mb-4">
          <ApiErrorNotice error={exportError} />
        </div>
      ) : null}

      {error !== null ? (
        <div className="mb-6">
          <ApiErrorNotice
            error={error}
            onRetry={() => {
              setReloadToken((t) => t + 1);
            }}
          />
        </div>
      ) : null}

      {dateWindow === null ? (
        <div className="rounded-container border border-dashed border-border bg-canvas p-8 text-center text-sm text-foreground-secondary">
          Ajusta las fechas para consultar analíticas (máximo {MAX_WINDOW_DAYS} días).
        </div>
      ) : loading ? (
        <Skeleton label="Cargando analíticas de ventas" blocks={4} height="h-28" />
      ) : activeTab === 'overview' ? (
        <OverviewTabPanel overview={overview} summary={summary} />
      ) : selectedStoreId === null ? (
        <div className="rounded-container border border-dashed border-border bg-canvas p-8 text-center text-sm text-foreground-secondary">
          Selecciona una sucursal para ver esta sección de analíticas.
        </div>
      ) : activeTab === 'operations' && operations !== null && peakHours !== null ? (
        <OperationsTabPanel operations={operations} peakHours={peakHours} />
      ) : activeTab === 'zones' && zones !== null ? (
        <ZonesCustomersTabPanel data={zones} />
      ) : activeTab === 'quality' &&
        ratingTrend !== null &&
        tickets !== null &&
        pauseEvents !== null ? (
        <QualitySupportTabPanel
          ratingTrend={ratingTrend}
          tickets={tickets}
          pauseEvents={pauseEvents}
        />
      ) : null}
    </div>
  );
}
