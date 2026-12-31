-- HU36: grupo de complemento para swap en comidas con complementos predeterminados.
-- grupo_complemento: etiqueta de agrupación (ej. "acompañamiento", "proteína") para que el
--   front-end sepa qué complementos son intercambiables entre sí dentro de la misma comida.
-- permite_swap_predeterminados: flag en comida que habilita la UI de intercambio.

ALTER TABLE complemento
    ADD COLUMN grupo_complemento VARCHAR(100) NULL;

ALTER TABLE comida
    ADD COLUMN permite_swap_predeterminados TINYINT(1) NOT NULL DEFAULT 0;
