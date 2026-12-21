-- HU22 (CARD-17) CA3/CA4: snapshot de los datos del invitado al registrarse y su
-- restauración al iniciar sesión desde otro dispositivo.
--
-- Las tres columnas son nullable: las cuentas creadas antes de esta migración no
-- tienen snapshot, y un cliente puede registrarse sin haber cargado contacto ni
-- carrito. Un NULL significa "no hay nada guardado", y el front conserva lo local.
--
-- carrito_activo es un blob JSON opaco con la forma { items, ofertas } tal como lo
-- serializa el carrito del front. No se consulta por SQL: solo se guarda entero y
-- se devuelve entero. El shape de ItemCarrito ya cambió una vez (v1 -> v2, cuando
-- `complementos` pasó de lista a mapa), así que TEXT evita atar el esquema de la
-- base a una forma que el front todavía mueve.
ALTER TABLE cuenta_cliente_web
    ADD COLUMN telefono VARCHAR(30) NULL AFTER nombre,
    ADD COLUMN direccion VARCHAR(255) NULL AFTER telefono,
    ADD COLUMN carrito_activo TEXT NULL AFTER direccion;
