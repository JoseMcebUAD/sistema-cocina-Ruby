-- ── Épica Paquete (subscripción semanal) · HU01/HU02 ──────────────────────────
-- Extiende suscripcion_semanal con los campos de la épica (snapshot inmutable
-- del paquete al momento de compra) + tabla hija con las comidas incluidas.
-- Todos los campos nuevos son NULL para no romper registros legacy pre-épica.

ALTER TABLE suscripcion_semanal
    ADD COLUMN id_paquete_template   INT          NULL
        COMMENT 'Template de origen (NULL para suscripciones legacy pre-épica)' AFTER origen,
    ADD COLUMN id_cuenta_cliente_web INT          NULL
        COMMENT 'FK a cuenta_cliente_web; requerido para compras web (HU05)'   AFTER id_paquete_template,
    ADD COLUMN fecha_inicio          DATE         NULL
        COMMENT 'Primer día habilitado del período activo'                     AFTER id_cuenta_cliente_web,
    ADD COLUMN fecha_expiracion      DATE         NULL
        COMMENT 'Último día habilitado; expira al cierre del horario'          AFTER fecha_inicio,
    ADD COLUMN duracion_semanas      INT          NULL
        COMMENT 'Snapshot de duración del template al momento de compra'       AFTER fecha_expiracion,
    ADD COLUMN dias_habilitados      VARCHAR(50)  NULL
        COMMENT 'Snapshot CSV de días habilitados al momento de compra'        AFTER duracion_semanas,
    ADD INDEX idx_suscripcion_cuenta_web  (id_cuenta_cliente_web),
    ADD INDEX idx_suscripcion_expiracion  (fecha_expiracion),
    ADD CONSTRAINT fk_suscripcion_paquete_template
        FOREIGN KEY (id_paquete_template) REFERENCES paquete_template (id_paquete_template)
        ON DELETE SET NULL,
    ADD CONSTRAINT fk_suscripcion_cuenta_cliente_web
        FOREIGN KEY (id_cuenta_cliente_web) REFERENCES cuenta_cliente_web (id_cuenta_cliente_web)
        ON DELETE SET NULL;

-- Snapshot inmutable de comidas incluidas por cada compra (HU02 lo poblará).
CREATE TABLE suscripcion_semanal_comida (
    id_suscripcion_semanal_comida INT           NOT NULL AUTO_INCREMENT,
    id_suscripcion_semanal        INT           NOT NULL,
    tipo_producto                 VARCHAR(20)   NOT NULL
        COMMENT 'COMIDA | DESAYUNO | COMPLEMENTO | PRODUCTO_COCINA — snapshot',
    id_producto                   INT           NOT NULL,
    nombre_al_momento             VARCHAR(255)  NOT NULL
        COMMENT 'Nombre del producto al momento de compra (snapshot inmutable)',
    cantidad                      INT           NOT NULL DEFAULT 1,
    PRIMARY KEY (id_suscripcion_semanal_comida),
    CONSTRAINT fk_suscripcion_comida_suscripcion
        FOREIGN KEY (id_suscripcion_semanal) REFERENCES suscripcion_semanal (id_suscripcion_semanal)
        ON DELETE CASCADE,
    INDEX idx_suscripcion_comida_suscripcion (id_suscripcion_semanal)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
