-- La lista "Mis pedidos" ordena por fecha: sin estos indices recorria todo el historial del local o
-- del cliente en cada carga.
CREATE INDEX IF NOT EXISTS idx_orders_restaurant_status_created
    ON public.orders(restaurant_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_client_created
    ON public.orders(client_id, created_at DESC);

-- El motivo con el que el repartidor anula un pedido admite 500 caracteres; el del rechazo de la tienda
-- sigue limitado a 200 por su peticion.
ALTER TABLE public.orders ALTER COLUMN cancel_reason_text TYPE varchar(500);
