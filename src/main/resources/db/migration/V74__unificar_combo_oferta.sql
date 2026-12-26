-- Unificación Combo → Oferta (sub-épica #121).
-- Agrega discriminador `tipo` a `oferta` y migra cada combo a una fila de oferta
-- con sus líneas en `oferta_linea`. Las tablas combo/combo_producto se mantienen
-- hasta que se elimine la FK combo_pedido.id_combo en una migración posterior
-- (pendiente de PASO 3 del refactor).

-- 1) Discriminador tipo: COMBO (el cliente lo elige) | REGLA (detectado por matching).
--    Default REGLA para no romper las ofertas existentes.
ALTER TABLE oferta
    ADD COLUMN tipo VARCHAR(10) NOT NULL DEFAULT 'REGLA'
        COMMENT 'COMBO|REGLA. COMBO = combo tradicional migrado; REGLA = oferta con matching automático.';

-- 2) Columna temporal para mapear id_combo → id_oferta recién creado.
--    Se elimina al final de la migración.
ALTER TABLE oferta
    ADD COLUMN id_combo_origen INT NULL
        COMMENT 'Temporal: id_combo original durante la migración V74. Se dropea al final.';

-- 3) Migrar cada combo a una oferta tipo COMBO.
--    Nombre: descripcion si existe; si no, "Combo #<id>" para cumplir NOT NULL.
INSERT INTO oferta (nombre, descripcion, precio_oferta, prioridad, activo, tipo, id_combo_origen)
SELECT
    COALESCE(NULLIF(TRIM(c.descripcion), ''), CONCAT('Combo #', c.id_combo)) AS nombre,
    c.descripcion,
    c.precio,
    0,
    CASE WHEN c.estatus = 'DISPONIBLE' THEN 1 ELSE 0 END,
    'COMBO',
    c.id_combo
FROM combo c;

-- 4) Migrar líneas de combo_producto a oferta_linea.
--    Solo COMIDA y PRODUCTO_COCINA tienen modo_match equivalente en oferta_linea.
--    DESAYUNO y COMPLEMENTO se omiten (no hay modo equivalente en v1, igual que la
--    exclusión documentada en TipoEntidadOferta).
INSERT INTO oferta_linea (id_oferta, modo_match, id_referencia, cantidad)
SELECT
    o.id_oferta,
    CASE cp.tipo_producto
        WHEN 'COMIDA'          THEN 'COMIDA_ESPECIFICA'
        WHEN 'PRODUCTO_COCINA' THEN 'PRODUCTO_ESPECIFICO'
    END AS modo_match,
    cp.id_producto,
    cp.cantidad
FROM combo_producto cp
JOIN oferta o ON o.id_combo_origen = cp.id_combo
WHERE cp.tipo_producto IN ('COMIDA', 'PRODUCTO_COCINA');

-- 5) Limpieza de columna temporal de mapeo.
ALTER TABLE oferta
    DROP COLUMN id_combo_origen;

-- 6) Limpiar datos legacy de anuncio_producto con tipo_producto='COMBO'.
--    El enum TipoProductoAnuncio ya no incluye COMBO; dejarlas rompería la
--    hidratación JPA con IllegalArgumentException. Las filas apuntaban al
--    id_combo original, que no tiene equivalente directo en la tabla oferta
--    migrada (oferta.id_oferta es auto-generado), así que se eliminan en
--    lugar de remapear.
DELETE FROM anuncio_producto WHERE tipo_producto = 'COMBO';
