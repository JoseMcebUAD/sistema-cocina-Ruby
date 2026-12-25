-- HU36 CA5: registra qué complemento predeterminado reemplazó el cliente y por cuál.
-- Tabla hija de comida_pedido (ON DELETE CASCADE): si se borra la línea de comida, se borran sus swaps.
-- id_complemento_original: complemento predeterminado de la comida que el cliente decidió cambiar.
-- id_complemento_elegido:  complemento activo del mismo grupo que el cliente eligió en su lugar.
-- precio_unitario:          snapshot del precioExtra del complemento elegido al momento del pedido.

CREATE TABLE swap_complemento_comida_pedido (
    id_swap              INT           NOT NULL AUTO_INCREMENT,
    id_comida_pedido     INT           NOT NULL,
    id_complemento_original INT        NOT NULL,
    id_complemento_elegido  INT        NOT NULL,
    precio_unitario      DECIMAL(8, 2) NOT NULL,

    PRIMARY KEY (id_swap),
    CONSTRAINT fk_swap_comida_pedido
        FOREIGN KEY (id_comida_pedido)
        REFERENCES comida_pedido (id_comida_pedido)
        ON DELETE CASCADE,
    CONSTRAINT fk_swap_comp_original
        FOREIGN KEY (id_complemento_original)
        REFERENCES complemento (id_complemento)
        ON DELETE RESTRICT,
    CONSTRAINT fk_swap_comp_elegido
        FOREIGN KEY (id_complemento_elegido)
        REFERENCES complemento (id_complemento)
        ON DELETE RESTRICT
);
