-- Guarda el id del Pedido creado por el webhook MP a partir del carrito_activo
-- del cliente (MP Fase 3, Card 136). Lo escribe aplicarAprobacionCarrito tras
-- crear el Pedido exitosamente; lo lee la Card 137 (GET /web/checkout/estado)
-- para que el frontend sepa cuando puede continuar al flujo de confirmacion.
--
-- Es un puntero de audit/consulta, no una FK: queda sin constraint para no
-- bloquear el borrado del pedido desde el panel admin si el cliente ya cerro.
--
-- Guard por information_schema: mismo patron que V77/V81. En bases de
-- desarrollo la columna puede haber sido agregada a mano antes de esta
-- migracion; MySQL 8 no acepta ADD COLUMN IF NOT EXISTS en ALTER TABLE.

SET @existe_columna := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME   = 'cliente'
      AND COLUMN_NAME  = 'carrito_ultimo_id_pedido'
);

SET @sql_columna := IF(@existe_columna = 0,
    'ALTER TABLE cliente ADD COLUMN carrito_ultimo_id_pedido BIGINT NULL COMMENT ''Ultimo Pedido creado por webhook MP desde carrito_activo (MP Fase 3)''',
    'DO 0'
);

PREPARE stmt FROM @sql_columna;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
