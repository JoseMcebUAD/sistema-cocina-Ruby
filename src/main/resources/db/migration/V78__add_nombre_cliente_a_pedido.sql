-- V78: Snapshot del nombre del cliente directamente en `pedido`.
--
-- Antes el nombre de los pedidos WEB se resolvía por COALESCE hasta `cliente.nombre`,
-- y PedidoWebService.sincronizarNombreCliente sobrescribía ese campo en cada save/update.
-- Como `cliente` es una fila por uuid_cliente (una por dispositivo/sesión), cambiar el
-- nombre en un pedido nuevo repintaba todos los pedidos históricos del mismo uuid.
--
-- La solución espeja el patrón ya usado por los pedidos COCINA (`pedido_cocina.nombre_cliente`
-- y `registro_cliente.nombre`): guardar el nombre en el propio pedido al momento del alta.

ALTER TABLE pedido
    ADD COLUMN nombre_cliente VARCHAR(255) NULL
        COMMENT 'Snapshot del nombre del cliente al crear/editar el pedido. Evita que renombres posteriores del Cliente alteren pedidos históricos.';

-- Backfill histórico: copia el último nombre conocido en `cliente` como mejor esfuerzo.
-- Es exactamente el nombre que la vista está mostrando hoy para esos pedidos, pero congelado.
UPDATE pedido p
    JOIN cliente c ON c.uuid_cliente = p.uuid_cliente
SET p.nombre_cliente = c.nombre
WHERE p.pedido_creado_desde = 'WEB'
  AND c.nombre IS NOT NULL;

-- Vista: `pedido.nombre_cliente` entra como primer término del COALESCE.
-- Los pedidos de cocina siguen cayendo a sus fuentes existentes (`pedido_cocina.nombre_cliente`
-- y `registro_cliente.nombre`) porque su nombre_cliente en `pedido` queda NULL.
CREATE OR REPLACE VIEW vista_resumen_pedido AS
SELECT p.id_pedido                                                       AS id_pedido,
       p.impreso                                                         AS impreso,
       p.pagado                                                          AS pagado,
       COALESCE(p.nombre_cliente, pc.nombre_cliente, rc.nombre, cli.nombre) AS nombre_cliente,
       p.metodo_pago_principal                                           AS metodo_pago_principal,
       p.metodo_pago_secundario                                          AS metodo_pago_secundario,
       p.tipo_pedido                                                     AS tipo_pedido,
       p.pedido_creado_desde                                             AS pedido_creado_desde,
       p.fecha_expedicion_pedido                                         AS fecha_expedicion_pedido,
       p.precio_final_orden                                              AS precio_final_orden,
       p.pago_cliente_principal                                          AS pago_cliente_principal,
       p.monto_recibido                                                  AS monto_recibido,
       COALESCE(r1.nombre, r2.nombre)                                    AS ruta,
       COALESCE(pd.direccion, pdc.domicilio)                             AS domicilio,
       COALESCE(pd.tarifa, pdc.precio_tarifa)                            AS precio_tarifa
FROM pedido p
         LEFT JOIN pedido_cocina pc ON pc.id_pedido = p.id_pedido
         LEFT JOIN pedido_domicilio pd ON pd.id_pedido = p.id_pedido
         LEFT JOIN ruta r1 ON r1.id_ruta = pd.id_ruta
         LEFT JOIN pedido_domicilio_cocina pdc ON pdc.id_pedido = p.id_pedido
         LEFT JOIN registro_cliente rc ON rc.id_registro_cliente = pdc.id_registro_cliente
         LEFT JOIN ruta r2 ON r2.id_ruta = pdc.id_ruta
         LEFT JOIN cliente cli ON cli.uuid_cliente = p.uuid_cliente;
