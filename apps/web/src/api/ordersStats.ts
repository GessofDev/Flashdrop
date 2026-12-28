import { sessionStore } from '@/session/tokenStore';

import { ApiError } from './ApiError';
import { apiBaseUrl } from './baseUrl';
import { request } from './client';
import { readErrorCode, readErrorMessage } from './errorBody';
import type { SalesSummaryResponse } from './types';

export type StatsGroupBy = 'day' | 'week' | 'month';
export type StatsExportDataset = 'orders' | 'products' | 'refunds' | 'tickets';

export interface StatsPeriodPoint {
  period: string;
  orderCount: number;
  revenue: number;
}

export interface StatsRefundBreakdown {
  totalAmount: number;
  countByStatus: Record<string, number>;
  countByType: Record<string, number>;
  countByReason: Record<string, number>;
}

export interface StatsOverviewResponse {
  restaurantId: number | string;
  from: string;
  to: string;
  groupBy: StatsGroupBy;
  timezone: string;
  totalOrders: number;
  totalRevenue: number;
  byPeriod: StatsPeriodPoint[];
  byStatus: Record<string, number>;
  refunds: StatsRefundBreakdown;
}

export interface PeakHourCell {
  /** ISO weekday: 1 (Monday) .. 7 (Sunday). */
  weekday: number;
  /** Local hour: 0 .. 23. */
  hour: number;
  orderCount: number;
  revenue: number;
}

export interface PeakHoursResponse {
  restaurantId: number | string;
  from: string;
  to: string;
  timezone: string;
  cells: PeakHourCell[];
}

export interface StageDuration {
  fromStatus: string;
  toStatus: string;
  avgSeconds: number;
  sampleCount: number;
}

export interface OperationsStatsResponse {
  restaurantId: number | string;
  from: string;
  to: string;
  totalOrders: number;
  avgAcceptanceSeconds: number | null;
  storeResponseExpiredCount: number;
  storeResponseExpiredRate: number;
  avgCourierWaitSeconds: number | null;
  courierTimeoutCount: number;
  ordersWithoutHistoryCount: number;
  historyCoverageFrom: string | null;
  stageDurations: StageDuration[];
  transitionsByActorRole: Record<string, number>;
}

export interface CommuneStats {
  commune: string;
  orderCount: number;
  avgDistanceKm: number | null;
  avgEstimatedMinutes: number | null;
}

export interface ZonesAndCustomersResponse {
  restaurantId: number | string;
  from: string;
  to: string;
  totalOrders: number;
  avgDistanceKm: number | null;
  newCustomers: number;
  returningCustomers: number;
  byCommune: CommuneStats[];
}

export interface SupportTicketsStatsResponse {
  restaurantId: number | string;
  from: string;
  to: string;
  scope: string;
  total: number;
  byStatus: Record<string, number>;
  byCategory: Record<string, number>;
  byPriority: Record<string, number>;
  avgResolutionSeconds: number | null;
}

export interface StatsWindowParams {
  from: string;
  to: string;
  tz?: string;
}

const DEFAULT_TIMEZONE = 'America/Santiago';

function parseFilename(disposition: string | null, fallback: string): string {
  if (disposition === null) {
    return fallback;
  }
  const match = /filename="?([^";]+)"?/i.exec(disposition);
  return match?.[1] ?? fallback;
}

function triggerDownload(blob: Blob, filename: string): void {
  const objectUrl = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = objectUrl;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(objectUrl);
}

/**
 * Restaurant analytics and CSV export endpoints backed by `orders-service`.
 */
export const ordersStatsApi = {
  getSalesSummary(
    restaurantId: number,
    params: { from: string; to: string; limit?: number },
  ): Promise<SalesSummaryResponse> {
    return request<SalesSummaryResponse>({
      path: `/api/orders/restaurants/${restaurantId}/sales-summary`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
        limit: params.limit,
      },
    });
  },

  getOverview(
    restaurantId: number,
    params: StatsWindowParams & { groupBy?: StatsGroupBy },
  ): Promise<StatsOverviewResponse> {
    return request<StatsOverviewResponse>({
      path: `/api/orders/restaurants/${restaurantId}/stats/overview`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
        groupBy: params.groupBy ?? 'day',
        tz: params.tz ?? DEFAULT_TIMEZONE,
      },
    });
  },

  getPeakHours(
    restaurantId: number,
    params: StatsWindowParams,
  ): Promise<PeakHoursResponse> {
    return request<PeakHoursResponse>({
      path: `/api/orders/restaurants/${restaurantId}/stats/peak-hours`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
        tz: params.tz ?? DEFAULT_TIMEZONE,
      },
    });
  },

  getOperations(
    restaurantId: number,
    params: Pick<StatsWindowParams, 'from' | 'to'>,
  ): Promise<OperationsStatsResponse> {
    return request<OperationsStatsResponse>({
      path: `/api/orders/restaurants/${restaurantId}/stats/operations`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
      },
    });
  },

  getZonesAndCustomers(
    restaurantId: number,
    params: Pick<StatsWindowParams, 'from' | 'to'>,
  ): Promise<ZonesAndCustomersResponse> {
    return request<ZonesAndCustomersResponse>({
      path: `/api/orders/restaurants/${restaurantId}/stats/zones-and-customers`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
      },
    });
  },

  getSupportTickets(
    restaurantId: number,
    params: Pick<StatsWindowParams, 'from' | 'to'>,
  ): Promise<SupportTicketsStatsResponse> {
    return request<SupportTicketsStatsResponse>({
      path: `/api/orders/restaurants/${restaurantId}/stats/support-tickets`,
      method: 'GET',
      responseShape: 'envelope',
      query: {
        from: params.from,
        to: params.to,
      },
    });
  },

  async downloadExportCsv(
    restaurantId: number,
    dataset: StatsExportDataset,
    params: StatsWindowParams,
  ): Promise<string> {
    const query = new URLSearchParams({
      dataset,
      from: params.from,
      to: params.to,
      tz: params.tz ?? DEFAULT_TIMEZONE,
    });
    const url = `${apiBaseUrl()}/api/orders/restaurants/${restaurantId}/stats/export?${query.toString()}`;
    const headers: Record<string, string> = {
      Accept: 'text/csv',
      'X-My-Store-Restaurant': String(restaurantId),
    };
    const tokens = sessionStore.getTokens();
    if (tokens !== null) {
      headers.Authorization = `Bearer ${tokens.accessToken}`;
    }

    const response = await fetch(url, { method: 'GET', headers });
    if (!response.ok) {
      let body: unknown;
      try {
        body = await response.json();
      } catch {
        body = null;
      }
      throw new ApiError(readErrorMessage(body) ?? 'No se pudo descargar el reporte CSV.', {
        status: response.status,
        code: readErrorCode(body),
        body,
      });
    }

    const blob = await response.blob();
    const fallbackName = `restaurant-${restaurantId}-${dataset}.csv`;
    const filename = parseFilename(response.headers.get('Content-Disposition'), fallbackName);
    triggerDownload(blob, filename);
    return filename;
  },
};
