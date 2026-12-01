-- D-26 y D-28: vencimiento de la aceptacion de la tienda y devolucion automatica.
--
-- Los pedidos que ya esperaban a la tienda no deben cancelarse de golpe al desplegar: pierden cualquier plazo antiguo.
UPDATE public.orders
   SET store_response_due_at = NULL
 WHERE status = 'Nuevo pedido';

-- auto_refund: si el pago entra en la devolucion automatica. Los de pedidos ya cerrados antes de esta funcion quedan
-- fuera (se revisan a mano); los demas, y todos los nuevos, entran.
ALTER TABLE public.payments
    ADD COLUMN IF NOT EXISTS auto_refund boolean NOT NULL DEFAULT true;

UPDATE public.payments p
   SET auto_refund = false
  FROM public.orders o
 WHERE o.id = p.order_id
   AND o.status IN ('Cancelado', 'Rechazado');
