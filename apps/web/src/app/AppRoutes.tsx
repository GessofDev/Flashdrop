import { Route, Routes } from 'react-router-dom';

import { AdminPage } from '@/components/admin';
import { LoginPage, PasswordRecoveryPage } from '@/components/auth';
import {
  CourierAvailablePage,
  CourierConsolePage,
  CourierHistoryPage,
} from '@/components/courier';
import { LegalPage } from '@/components/legal';
import { KitchenBoardPage } from '@/components/kitchen';
import { MarketplacePage, RestaurantPage } from '@/components/marketplace';
import { OrderListPage, OrderTrackingPage } from '@/components/orders';
import { ProfilePage } from '@/components/profile';
import {
  StoreAnalyticsPage,
  StoreDispatchHistoryPage,
  StoreCatalogPage,
  StoreHoursPage,
  StoreLocationPage,
} from '@/components/store';

import { ProtectedLayout } from './ProtectedLayout';
import { NotFoundPage } from './NotFoundPage';
import { routePaths } from './routePaths';

/**
 * Routes of the app.
 *
 * The login and the password recovery are public; every other screen lives inside the protected
 * layout, which holds the guard and the canonical shell.
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route path={routePaths.login} element={<LoginPage />} />
      <Route path={routePaths.passwordRecovery} element={<PasswordRecoveryPage />} />
      <Route path={routePaths.terms} element={<LegalPage document="terms" />} />
      <Route path={routePaths.privacy} element={<LegalPage document="privacy" />} />
      <Route element={<ProtectedLayout />}>
        <Route path={routePaths.marketplace} element={<MarketplacePage />} />
        <Route path={routePaths.restaurant} element={<RestaurantPage />} />
        <Route path={routePaths.orders} element={<OrderListPage />} />
        <Route path={routePaths.orderDetail} element={<OrderTrackingPage />} />
        <Route path={routePaths.storeCatalog} element={<StoreCatalogPage />} />
        <Route path={routePaths.storeKds} element={<KitchenBoardPage />} />
        <Route path={routePaths.storeAnalytics} element={<StoreAnalyticsPage />} />
        <Route path={routePaths.storeHours} element={<StoreHoursPage />} />
        <Route path={routePaths.storeLocation} element={<StoreLocationPage />} />
        <Route path={routePaths.courier} element={<CourierConsolePage />} />
        <Route path={routePaths.courierAvailable} element={<CourierAvailablePage />} />
        <Route path={routePaths.courierHistory} element={<CourierHistoryPage />} />
        <Route path={routePaths.profile} element={<ProfilePage />} />
        <Route path={routePaths.admin} element={<AdminPage />} />
        <Route path={routePaths.storeDispatchHistory} element={<StoreDispatchHistoryPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
