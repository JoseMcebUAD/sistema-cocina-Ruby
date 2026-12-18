CREATE TABLE alta_demanda (
    id_alta_demanda INT          NOT NULL AUTO_INCREMENT,
    activo          BOOLEAN      NOT NULL DEFAULT FALSE,
    actualizado_en  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id_alta_demanda)
);

-- Singleton: siempre existe exactamente un registro con id = 1
INSERT INTO alta_demanda (id_alta_demanda, activo) VALUES (1, false);
