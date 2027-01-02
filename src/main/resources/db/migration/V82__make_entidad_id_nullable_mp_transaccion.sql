-- Prepara mercadopago_transaccion para registrar pagos de carritos (MP Fase 3).
--
-- Hasta ahora `entidad_id` era BIGINT NOT NULL y `tipo_entidad` solo aceptaba
-- `PEDIDO`/`SUSCRIPCION`. Con Fase 3 aparece un tercer tipo: CARRITO, cuyo
-- identificador es el `uuid_cliente` (VARCHAR). El UUID viaja completo en
-- `external_reference` (prefijo `CARRITO_<uuid>`), asi que no necesitamos una
-- columna extra — pero si hace falta:
--   1) permitir `entidad_id` NULL (no hay Long para el caso CARRITO),
--   2) agregar `CARRITO` al ENUM `tipo_entidad` para que JPA
--      (`@Enumerated(EnumType.STRING)`) pueda persistir ese literal sin que
--      MySQL lo rechace con "Data truncated for column 'tipo_entidad'".
--
-- Los registros existentes (PEDIDO y SUSCRIPCION) mantienen su valor; solo las
-- filas nuevas con tipo CARRITO insertaran entidad_id NULL. Card 136 leera el
-- UUID desde `external_reference`.
--
-- Guard por information_schema para entidad_id: en bases de desarrollo la
-- columna puede estar ya nullable por un ajuste manual. MySQL 8 no acepta
-- MODIFY COLUMN IF NOT EXISTS, asi que consultamos la metadata antes.
--
-- Para el ENUM no usamos guard: MODIFY COLUMN con un conjunto de valores
-- superset del actual es idempotente en MySQL 8 — no falla si CARRITO ya esta.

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

ALTER TABLE mercadopago_transaccion
    MODIFY COLUMN tipo_entidad
        ENUM('PEDIDO','SUSCRIPCION','CARRITO') NOT NULL
        COMMENT 'Tipo de entidad asociada: PEDIDO/SUSCRIPCION (entidad_id Long) o CARRITO (uuid en external_reference)';
