-- Nota del cliente por linea del pedido («sin queso», «alergico a los camarones»).
--
-- Hasta ahora lo unico que llegaba a cocina era `pedido.comentario`, uno solo
-- para todo el pedido y limitado a 100 caracteres. El carrito web ya capturaba
-- una nota por platillo y la tiraba al construir el payload, asi que la
-- indicacion del cliente no salia nunca del navegador.
--
-- NULL = esa linea no lleva nota. Se deja nullable a proposito: ni los pedidos
-- ya guardados ni los que manda la app de cocina (que no envia el campo) tienen
-- por que traerla, y asi ninguno de los dos necesita cambiar para seguir
-- funcionando.
--
-- 150 caracteres es el tope que ya aplica el modal del carrito web
-- (`productoModal.tsx`, contador «n/150»); la columna lo respeta en vez de
-- inventar otro limite que recortaria la nota a media frase.

ALTER TABLE comida_pedido          ADD COLUMN nota VARCHAR(150) NULL DEFAULT NULL;
ALTER TABLE desayuno_pedido        ADD COLUMN nota VARCHAR(150) NULL DEFAULT NULL;
ALTER TABLE basico_pedido          ADD COLUMN nota VARCHAR(150) NULL DEFAULT NULL;
ALTER TABLE producto_cocina_pedido ADD COLUMN nota VARCHAR(150) NULL DEFAULT NULL;
ALTER TABLE combo_pedido           ADD COLUMN nota VARCHAR(150) NULL DEFAULT NULL;
