-- Fondo inicial de caja por día y semilla configurable.
-- Un solo fondo por día (UNIQUE en fecha), editable múltiples veces el mismo día.
-- La semilla es un singleton (siempre id=1) con valor inicial de $150.

CREATE TABLE fondo_caja (
    id_fondo_caja   INT          NOT NULL AUTO_INCREMENT,
    fecha           DATE         NOT NULL,
    monto           DECIMAL(10,2) NOT NULL,
    creado_en       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_en  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id_fondo_caja),
    UNIQUE KEY uq_fondo_caja_fecha (fecha)
);

CREATE TABLE fondo_caja_semilla (
    id    INT          NOT NULL,
    monto DECIMAL(10,2) NOT NULL,
    PRIMARY KEY (id)
);

-- Semilla inicial: $150 (el único registro que existirá, siempre id=1)
INSERT INTO fondo_caja_semilla (id, monto) VALUES (1, 150.00);
