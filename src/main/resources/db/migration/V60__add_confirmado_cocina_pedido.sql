-- Ventana de prórroga de 3 minutos antes de confirmar el pedido web a cocina.
-- NULL = pedido todavía en la ventana (editable, no visible en el dashboard).
-- Valor = instante en que un scheduler lo envió a cocina (ya no editable).
ALTER TABLE pedido
  ADD COLUMN confirmado_cocina_en DATETIME NULL DEFAULT NULL;
