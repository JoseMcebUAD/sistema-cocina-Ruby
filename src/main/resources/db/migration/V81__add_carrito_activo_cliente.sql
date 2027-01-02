-- Persiste el carrito web del visitante antes del checkout con Mercado Pago.
--
-- Hasta Fase 2, el carrito solo vivía en el frontend hasta que el cliente
-- confirmaba el pedido, y el Pedido se creaba antes del redirect a MP. Si el
-- cliente abandonaba el pago, quedaba un Pedido fantasma marcado como "no
-- pagado" que la cocina tenía que limpiar a mano.
--
-- Con Fase 3 el flujo cambia: al elegir MP el carrito se guarda server-side
-- bajo el uuid_cliente, se redirige a MP sin crear Pedido, y el Pedido lo crea
-- el webhook solo al confirmarse el pago. Esta columna es ese almacén.
--
-- Por qué va en `cliente` y no en `cuenta_cliente_web`: la columna
-- cuenta.carrito_activo ya existe desde HU22 pero solo cubre usuarios
-- registrados. El carrito de MP tiene que funcionar también para invitados,
-- identificados solo por su uuid_cliente (que vive en `cliente`).
--
-- El guard por information_schema replica el patrón de V77: en algunas bases
-- de desarrollo la columna puede haberse agregado a mano fuera de Flyway, y
-- MySQL 8 no acepta ADD COLUMN IF NOT EXISTS en ALTER TABLE.

SET @existe_columna := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME   = 'cliente'
      AND COLUMN_NAME  = 'carrito_activo'
);

SET @sql_columna := IF(@existe_columna = 0,
    'ALTER TABLE cliente ADD COLUMN carrito_activo TEXT NULL COMMENT ''Snapshot JSON del carrito web antes del checkout MP; null = sin checkout en vuelo''',
    'DO 0'
);

PREPARE stmt FROM @sql_columna;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
