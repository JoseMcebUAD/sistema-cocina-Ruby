-- Actualiza el COMMENT de tipo_producto para reflejar el rename de
-- TipoLineaCombo → CategoriaProducto (refactor CARD-122).
ALTER TABLE paquete_template_comida
    MODIFY COLUMN tipo_producto VARCHAR(20) NOT NULL
        COMMENT 'COMIDA | DESAYUNO | COMPLEMENTO | PRODUCTO_COCINA (CategoriaProducto)';
