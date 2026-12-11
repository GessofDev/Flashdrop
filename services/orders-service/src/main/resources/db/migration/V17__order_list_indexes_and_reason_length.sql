-- La lista "Mis pedidos" ordena por fecha: sin estos indices recorria todo el historial del local o
-- del cliente en cada carga.
CREATE INDEX IF NOT EXISTS idx_orders_restaurant_status_created
    ON public.orders(restaurant_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_client_created
    ON public.orders(client_id, created_at DESC);
