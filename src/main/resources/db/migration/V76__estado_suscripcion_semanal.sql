-- ── CARD-149 · Estado explicito de la suscripcion semanal ─────────────────────
-- Desde CARD-146 la suscripcion nace inactiva y la cocina la habilita a mano al
-- recibir el pago. Con solo el booleano `activo` no se podia distinguir «recien
-- comprada, esperando a que la cocina confirme» de «apagada», que es lo que la
-- HU40 necesita mostrar en el perfil del cliente.
--
-- Son dos estados por decision del negocio (2026-12-27): apagar una activa la
-- devuelve a PENDIENTE_PAGO, no existe un estado de cancelada.
--
-- `activo` se conserva y se mantiene en sintonia con el estado: lo leen 26 puntos
-- del codigo y migrarlos excede esta card.
--
-- Numerada V76 y no V74 a proposito: la rama feature/unificacion-combo-oferta ya
-- publico V74 y V75 en origin. Cuando esa rama se mergee habra que renumerarlas
-- por encima de esta, porque spring.flyway.outOfOrder no esta activado.

ALTER TABLE suscripcion_semanal
    ADD COLUMN estado VARCHAR(15) NOT NULL DEFAULT 'PENDIENTE_PAGO'
        COMMENT 'PENDIENTE_PAGO: comprada, esperando que la cocina confirme el pago. ACTIVA: habilitada por la cocina'
        AFTER activo,
    ADD INDEX idx_suscripcion_estado (estado);

-- Alinea las filas que ya existen con el flag que traian.
UPDATE suscripcion_semanal
SET estado = CASE WHEN activo = 1 THEN 'ACTIVA' ELSE 'PENDIENTE_PAGO' END;
