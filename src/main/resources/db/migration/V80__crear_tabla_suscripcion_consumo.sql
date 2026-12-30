-- ── Consumo de la suscripcion semanal ─────────────────────────────────────────
-- Hasta ahora la suscripcion se vendia pero ningun pedido la descontaba:
-- `SuscripcionSemanalService.simular()` calculaba la cobertura en modo readOnly
-- y el front mostraba el total rebajado, pero el pedido se guardaba con el
-- precio bruto. El cliente veia un numero y se le cobraba otro.
--
-- Esta tabla es el registro que faltaba. Cumple tres funciones:
--   1. Snapshot: cuanto cubrio la suscripcion en un pedido concreto, con el
--      precio del momento, igual que hace `oferta_pedido` con las ofertas.
--   2. Cupo diario: sumando `unidades` por (suscripcion, fecha) sale lo ya
--      gastado hoy, que es lo que permite aplicar la regla «no acumulable por
--      dia» que la HU03 dejo pendiente.
--   3. Trazabilidad para la cocina y para una eventual disputa de cobro.
--
-- `id_comida_pedido` se guarda para poder mostrar que linea quedo cubierta en
-- el ticket y en el historial. Es ON DELETE CASCADE porque al editar un pedido
-- las lineas se borran y se repueblan: el consumo se recalcula en esa pasada.
--
-- Numerada V80: V79 ya esta publicada en otra rama remota, y
-- spring.flyway.outOfOrder no esta activado.

CREATE TABLE suscripcion_consumo (
    id_suscripcion_consumo  INT           NOT NULL AUTO_INCREMENT,
    id_suscripcion_semanal  INT           NOT NULL,
    id_pedido               INT           NOT NULL,
    id_comida_pedido        INT           NULL,
    fecha_consumo           DATE          NOT NULL
        COMMENT 'Dia al que se imputa el cupo, en zona America/Merida',
    unidades                INT           NOT NULL
        COMMENT 'Medias comidas cubiertas por esta linea',
    monto_cubierto          DECIMAL(10,2) NOT NULL
        COMMENT 'Snapshot de comida.precio_media * unidades al momento del pedido',
    creado_en               DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (id_suscripcion_consumo),

    CONSTRAINT fk_suscripcion_consumo_suscripcion
        FOREIGN KEY (id_suscripcion_semanal) REFERENCES suscripcion_semanal (id_suscripcion_semanal)
        ON DELETE RESTRICT,
    CONSTRAINT fk_suscripcion_consumo_pedido
        FOREIGN KEY (id_pedido) REFERENCES pedido (id_pedido)
        ON DELETE CASCADE,
    CONSTRAINT fk_suscripcion_consumo_comida_pedido
        FOREIGN KEY (id_comida_pedido) REFERENCES comida_pedido (id_comida_pedido)
        ON DELETE CASCADE,

    -- El cupo del dia se consulta en cada alta de pedido: sin este indice la
    -- suma seria un full scan que crece con cada pedido cubierto.
    INDEX idx_suscripcion_consumo_cupo (id_suscripcion_semanal, fecha_consumo),
    INDEX idx_suscripcion_consumo_pedido (id_pedido)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
