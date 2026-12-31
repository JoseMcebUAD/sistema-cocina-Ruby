-- Prepara mercadopago_transaccion para registrar pagos de carritos (MP Fase 3).
--
-- Hasta ahora `entidad_id` era BIGINT NOT NULL porque toda transaccion
-- correspondia a un Pedido o Suscripcion identificados por un Long. Con Fase 3
-- aparece un tercer tipo de entidad: CARRITO, cuyo identificador es el
-- `uuid_cliente` (VARCHAR). El UUID ya viaja completo en `external_reference`
-- (prefijo `CARRITO_<uuid>`), asi que no necesitamos una columna extra —
-- simplemente permitimos que `entidad_id` sea NULL cuando tipo = CARRITO.
--
-- Los registros existentes (PEDIDO y SUSCRIPCION) mantienen su valor; solo las
-- filas nuevas con tipo CARRITO insertaran NULL. Card 136 leera el UUID
-- directamente desde `external_reference`.
--
-- Guard por information_schema: la columna puede estar ya nullable en bases de
-- desarrollo que la hayan ajustado a mano. MySQL 8 no acepta MODIFY COLUMN
-- IF NOT EXISTS, asi que consultamos la metadata antes de aplicar.

SET @es_nullable := (
    SELECT IS_NULLABLE
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME   = 'mercadopago_transaccion'
      AND COLUMN_NAME  = 'entidad_id'
);

SET @sql_columna := IF(@es_nullable = 'NO',
    'ALTER TABLE mercadopago_transaccion MODIFY COLUMN entidad_id BIGINT NULL COMMENT ''NULL cuando tipo_entidad = CARRITO (UUID en external_reference)''',
    'DO 0'
);

PREPARE stmt FROM @sql_columna;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
