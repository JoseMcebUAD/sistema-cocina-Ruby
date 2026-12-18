-- V61: Infraestructura de MercadoPago (pedidos y suscripciones).
-- Amplia el enum MetodoPago, crea la tabla de transacciones MP y expone la
-- fecha de aprobacion MP en la vista de resumen para que la mobile y el canal
-- web la lean sin consultar la tabla directamente.

-- 1. Extender el enum MetodoPago en pedido.
ALTER TABLE pedido
    MODIFY COLUMN metodo_pago_principal
        ENUM('TARJETA','EFECTIVO','TRANSFERENCIA','MERCADO_PAGO') NOT NULL;

-- metodo_pago_secundario quedo NULL desde V8; mantenemos esa nullabilidad.
ALTER TABLE pedido
    MODIFY COLUMN metodo_pago_secundario
        ENUM('TARJETA','EFECTIVO','TRANSFERENCIA','MERCADO_PAGO') NULL;

-- 2. Tabla de transacciones MP.
-- UNIQUE(payment_id) + INDEX idx_entidad habilitan idempotencia del webhook
-- y lookup eficiente desde la vista por (tipo_entidad, entidad_id).
CREATE TABLE mercadopago_transaccion (
    id_mercadopago_transaccion BIGINT AUTO_INCREMENT PRIMARY KEY,
    payment_id                 VARCHAR(50)   NOT NULL,
    preference_id              VARCHAR(100)  NULL,
    external_reference         VARCHAR(100)  NULL,
    tipo_entidad               ENUM('PEDIDO','SUSCRIPCION') NOT NULL,
    entidad_id                 BIGINT        NOT NULL,
    status                     VARCHAR(30)   NOT NULL
        COMMENT 'approved | pending | rejected | in_process | cancelled | refunded',
    status_detail              VARCHAR(100)  NULL,
    monto                      DECIMAL(10,2) NOT NULL,
    moneda                     VARCHAR(3)    NOT NULL DEFAULT 'MXN',
    payer_email                VARCHAR(255)  NULL,
    fecha_creacion             DATETIME      NOT NULL
        COMMENT 'date_created reportado por MercadoPago',
    fecha_aprobacion           DATETIME      NULL
        COMMENT 'date_approved reportado por MercadoPago; NULL si el pago no fue aprobado',
    fecha_registro             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    raw_notification           JSON          NULL
        COMMENT 'Ultima respuesta del SDK Payment.find, para auditoria y debugging',
    UNIQUE KEY uk_mp_payment_id (payment_id),
    INDEX idx_mp_entidad (tipo_entidad, entidad_id),
    INDEX idx_mp_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Vista de resumen con fecha_aprobacion_mp.
-- Se recrea completa; mantiene todas las columnas de V21 y agrega la aprobacion
-- MP mediante LEFT JOIN por (tipo_entidad='PEDIDO', entidad_id=id_pedido).
CREATE OR REPLACE VIEW vista_resumen_pedido AS
SELECT
    p.id_pedido                                        AS id_pedido,
    p.impreso                                          AS impreso,
    p.pagado                                           AS pagado,
    COALESCE(pc.nombre_cliente, rc.nombre, cli.nombre) AS nombre_cliente,
    p.metodo_pago_principal                            AS metodo_pago_principal,
    p.metodo_pago_secundario                           AS metodo_pago_secundario,
    p.tipo_pedido                                      AS tipo_pedido,
    p.pedido_creado_desde                              AS pedido_creado_desde,
    p.fecha_expedicion_pedido                          AS fecha_expedicion_pedido,
    p.precio_final_orden                               AS precio_final_orden,
    p.pago_cliente_principal                           AS pago_cliente_principal,
    COALESCE(r1.nombre, r2.nombre)                     AS ruta,
    COALESCE(pd.direccion, pdc.domicilio)              AS domicilio,
    COALESCE(pd.tarifa, pdc.precio_tarifa)             AS precio_tarifa,
    mpt.fecha_aprobacion                               AS fecha_aprobacion_mp
FROM pedido p
LEFT JOIN pedido_cocina           pc  ON pc.id_pedido            = p.id_pedido
LEFT JOIN pedido_domicilio        pd  ON pd.id_pedido            = p.id_pedido
LEFT JOIN ruta                    r1  ON r1.id_ruta              = pd.id_ruta
LEFT JOIN pedido_domicilio_cocina pdc ON pdc.id_pedido           = p.id_pedido
LEFT JOIN registro_cliente        rc  ON rc.id_registro_cliente  = pdc.id_registro_cliente
LEFT JOIN ruta                    r2  ON r2.id_ruta              = pdc.id_ruta
LEFT JOIN cliente                 cli ON cli.uuid_cliente        = p.uuid_cliente
LEFT JOIN mercadopago_transaccion mpt
       ON mpt.tipo_entidad = 'PEDIDO'
      AND mpt.entidad_id   = p.id_pedido
      AND mpt.status       = 'approved';
