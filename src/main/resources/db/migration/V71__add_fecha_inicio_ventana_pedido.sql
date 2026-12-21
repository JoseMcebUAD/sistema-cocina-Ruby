-- HU33: Timer de edición del pedido arranca al confirmar pago MercadoPago.
-- Para pedidos no-MP la ventana sigue arrancando en fecha_expedicion_pedido.
-- Para pedidos MercadoPago la ventana queda NULL hasta que el webhook approved
-- la active en MercadoPagoService.aplicarAprobacionPedido.

ALTER TABLE pedido
    ADD COLUMN fecha_inicio_ventana DATETIME NULL;

-- Backfill: pedidos existentes mantienen la semántica previa.
-- - No-MP o MP ya pagado: la ventana arrancó cuando se creó el pedido.
-- - MP sin pagar: quedan en NULL; el scheduler los ignorará con la nueva query
--   findVentanaExpirada, consistente con la nueva regla de negocio.
UPDATE pedido
SET fecha_inicio_ventana = fecha_expedicion_pedido
WHERE metodo_pago_principal != 'MERCADO_PAGO'
   OR pagado = TRUE;
