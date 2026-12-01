-- F1: motivo con el que la tienda rechaza un pedido. El codigo se guarda en orders.cancel_reason (V14); esta columna
-- guarda el detalle que escribe la tienda. Nullable: los pedidos anteriores y las APK antiguas no lo envian.
ALTER TABLE public.orders
    ADD COLUMN IF NOT EXISTS cancel_reason_text varchar(200);
