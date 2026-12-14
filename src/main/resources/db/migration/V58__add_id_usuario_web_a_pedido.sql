-- Columna que enlaza un pedido con una cuenta web registrada (id_usuario_web).
-- FK hacia la futura tabla `usuario_web` se agrega en la migración de HU22 para
-- no crear dependencia de orden de migración con esta.
-- La condición `AND id_usuario_web IS NULL` del bulk UPDATE en AsociarPedidosListener
-- garantiza que pedidos ya reclamados no cambien de dueño (CA3).
ALTER TABLE pedido ADD COLUMN id_usuario_web INT NULL;

CREATE INDEX idx_pedido_id_usuario_web ON pedido (id_usuario_web);
