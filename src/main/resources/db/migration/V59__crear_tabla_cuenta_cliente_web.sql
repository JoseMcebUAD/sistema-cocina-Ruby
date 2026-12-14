CREATE TABLE cuenta_cliente_web (
    id_cuenta_cliente_web INT          NOT NULL AUTO_INCREMENT,
    correo                VARCHAR(255) NOT NULL,
    password_hash         VARCHAR(255) NOT NULL,
    nombre                VARCHAR(100) NULL,
    activo                TINYINT(1)   NOT NULL DEFAULT 1,
    fecha_creacion        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion   DATETIME     NULL     ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_cuenta_cliente_web PRIMARY KEY (id_cuenta_cliente_web),
    CONSTRAINT uq_cuenta_correo       UNIQUE     (correo)
);

-- FK aplazada de V58: se crea aqui para garantizar que la tabla cuenta_cliente_web
-- ya existe cuando se agrega la restriccion sobre pedido.id_usuario_web.
ALTER TABLE pedido
    ADD CONSTRAINT fk_pedido_cuenta_cliente_web
        FOREIGN KEY (id_usuario_web)
        REFERENCES cuenta_cliente_web (id_cuenta_cliente_web)
        ON UPDATE CASCADE
        ON DELETE SET NULL;
