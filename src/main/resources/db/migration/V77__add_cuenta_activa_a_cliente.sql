-- Sesión de cuenta del dispositivo.
--
-- Hasta ahora el backend no guardaba en ninguna parte si la sesión de un
-- dispositivo pertenecía a una cuenta: lo deducía mirando si algún pedido viejo
-- de ese `uuid_cliente` tenía `id_usuario_web`. Ese sello es permanente, así
-- que un dispositivo que alguna vez inició sesión seguía contando como
-- "con cuenta" para siempre — también después de cerrar sesión, y por eso el
-- historial completo seguía visible y el tope anónimo de 5 nunca se aplicaba.
--
-- Esta columna guarda el dato de verdad: qué cuenta tiene la sesión ABIERTA en
-- este dispositivo. Se escribe al registrarse y al iniciar sesión, y vuelve a
-- NULL al cerrarla.
--
-- Por qué va guardada y no con un ALTER a secas: en la base de desarrollo de al
-- menos una máquina la columna ya existía, agregada a mano y con su foreign
-- key, sin pasar por ninguna migración (no figura en flyway_schema_history ni en
-- ninguna rama del repo). Sobre esa base un ALTER directo aborta con "Duplicate
-- column name" y deja la aplicación sin arrancar. MySQL 8 no acepta
-- `ADD COLUMN IF NOT EXISTS`, así que la guarda se hace consultando
-- information_schema. En una base limpia el efecto es exactamente el mismo.

SET @existe_columna := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME   = 'cliente'
      AND COLUMN_NAME  = 'id_cuenta_cliente_web'
);

SET @sql_columna := IF(@existe_columna = 0,
    'ALTER TABLE cliente ADD COLUMN id_cuenta_cliente_web INT NULL COMMENT ''Cuenta web con sesion abierta en este dispositivo; NULL = invitado''',
    'DO 0'
);

PREPARE stmt FROM @sql_columna;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- El índice se guarda aparte: donde la columna ya estaba, su foreign key dejó
-- un índice propio y crear otro sería duplicarlo.
SET @existe_indice := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME   = 'cliente'
      AND COLUMN_NAME  = 'id_cuenta_cliente_web'
);

SET @sql_indice := IF(@existe_indice = 0,
    'CREATE INDEX idx_cliente_cuenta_web ON cliente (id_cuenta_cliente_web)',
    'DO 0'
);

PREPARE stmt FROM @sql_indice;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
