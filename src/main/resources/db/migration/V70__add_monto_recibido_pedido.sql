-- V70: Agrega columna monto_recibido a pedido para rastrear el monto neto recibido
-- en pagos con MERCADO_PAGO (tras comisión) y unificarlos con TRANSFERENCIA en reportes.
--
-- Regla de negocio:
--   - Pedidos no-MP: monto_recibido = precio_final_orden (se setea al crear el pedido)
--   - Pedidos MP aprobados: monto_recibido = monto_neto de mercadopago_transaccion
--   - Pedidos MP sin aprobar: monto_recibido = NULL (SQL ignora NULLs en SUM)
--
-- Backfill histórico:
--   1. Todos los pedidos no-MP existentes reciben precio_final_orden.
--   2. Pedidos MP aprobados reciben monto_neto de la transacción, con fallback a precio_final_orden.

ALTER TABLE pedido
    ADD COLUMN monto_recibido DECIMAL(10, 2) NULL
        COMMENT 'Monto neto recibido: precio_final_orden para no-MP; monto_neto de MP al aprobar webhook. NULL = MP aún no aprobado.';

-- Backfill 1: pedidos no pagados con MP
UPDATE pedido
SET monto_recibido = precio_final_orden
WHERE metodo_pago_principal != 'MERCADO_PAGO'
   OR metodo_pago_principal IS NULL;

-- Backfill 2: pedidos MP aprobados — usar monto_neto de la transacción más reciente aprobada.
-- La subquery filtra por MAX(fecha_registro) para garantizar determinismo cuando un pedido
-- tiene más de una fila 'approved' en mercadopago_transaccion (reintento de webhook, etc.).
UPDATE pedido p
         INNER JOIN (SELECT mt1.entidad_id,
                            COALESCE(mt1.monto_neto,
                                     (SELECT precio_final_orden FROM pedido WHERE id_pedido = mt1.entidad_id)
                            ) AS monto_calculado
                     FROM mercadopago_transaccion mt1
                     WHERE mt1.tipo_entidad = 'PEDIDO'
                       AND mt1.status = 'approved'
                       AND mt1.fecha_registro = (
                           SELECT MAX(t2.fecha_registro)
                           FROM mercadopago_transaccion t2
                           WHERE t2.entidad_id = mt1.entidad_id
                             AND t2.tipo_entidad = 'PEDIDO'
                             AND t2.status = 'approved'
                       )) AS mp ON mp.entidad_id = p.id_pedido
SET p.monto_recibido = mp.monto_calculado
WHERE p.metodo_pago_principal = 'MERCADO_PAGO'
  AND p.pagado = 1;

-- Actualizar la vista para exponer monto_recibido al módulo de caja/estadísticas
CREATE OR REPLACE VIEW vista_resumen_pedido AS
SELECT p.id_pedido                                        AS id_pedido,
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
       p.monto_recibido                                   AS monto_recibido,
       COALESCE(r1.nombre, r2.nombre)                     AS ruta,
       COALESCE(pd.direccion, pdc.domicilio)              AS domicilio,
       COALESCE(pd.tarifa, pdc.precio_tarifa)             AS precio_tarifa
FROM pedido p
         LEFT JOIN pedido_cocina pc ON pc.id_pedido = p.id_pedido
         LEFT JOIN pedido_domicilio pd ON pd.id_pedido = p.id_pedido
         LEFT JOIN ruta r1 ON r1.id_ruta = pd.id_ruta
         LEFT JOIN pedido_domicilio_cocina pdc ON pdc.id_pedido = p.id_pedido
         LEFT JOIN registro_cliente rc ON rc.id_registro_cliente = pdc.id_registro_cliente
         LEFT JOIN ruta r2 ON r2.id_ruta = pdc.id_ruta
         LEFT JOIN cliente cli ON cli.uuid_cliente = p.uuid_cliente;
