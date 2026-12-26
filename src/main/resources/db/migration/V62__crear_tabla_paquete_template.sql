-- ── Épica Paquete (subscripción semanal) · HU01 ───────────────────────────────
-- Template editable por el admin. Cada compra genera un snapshot inmutable
-- en suscripcion_semanal (ver V62).

CREATE TABLE paquete_template (
    id_paquete_template   INT           NOT NULL AUTO_INCREMENT,
    nombre                VARCHAR(100)  NOT NULL
        COMMENT 'Nombre visible en el catálogo',
    descripcion           VARCHAR(400)  NULL,
    precio                DECIMAL(7,2)  NOT NULL
        COMMENT 'Precio cobrado al cliente por todo el período',
    duracion_semanas      INT           NOT NULL DEFAULT 1
        COMMENT 'Duración del paquete en semanas (≥ 1)',
    dias_habilitados      VARCHAR(50)   NOT NULL DEFAULT 'LUN,MAR,MIE,JUE,VIE'
        COMMENT 'CSV de días: LUN,MAR,MIE,JUE,VIE,SAB,DOM (al menos uno)',
    comidas_por_dia       INT           NOT NULL DEFAULT 1
        COMMENT 'Comidas gratis contratadas por día habilitado',
    fecha_inicio_opcional DATE          NULL
        COMMENT 'Si NULL: al comprar se calcula como primer día habilitado ≥ hoy',
    estatus               VARCHAR(20)   NOT NULL DEFAULT 'DISPONIBLE'
        COMMENT 'DISPONIBLE | NO_DISPONIBLE | AGOTADO',
    PRIMARY KEY (id_paquete_template)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE paquete_template_comida (
    id_paquete_template_comida INT          NOT NULL AUTO_INCREMENT,
    id_paquete_template        INT          NOT NULL,
    tipo_producto              VARCHAR(20)  NOT NULL
        COMMENT 'COMIDA | DESAYUNO | COMPLEMENTO | PRODUCTO_COCINA (CategoriaProducto)',
    id_producto                INT          NOT NULL,
    cantidad                   INT          NOT NULL DEFAULT 1,
    PRIMARY KEY (id_paquete_template_comida),
    CONSTRAINT fk_paquete_template_comida_template
        FOREIGN KEY (id_paquete_template) REFERENCES paquete_template (id_paquete_template)
        ON DELETE CASCADE,
    CONSTRAINT uq_paquete_template_comida
        UNIQUE (id_paquete_template, tipo_producto, id_producto)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
