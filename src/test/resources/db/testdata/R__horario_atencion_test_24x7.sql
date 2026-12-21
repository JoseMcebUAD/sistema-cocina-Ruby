-- Horario de atención para la base de TEST: los 7 días, las 24 horas.
--
-- Vive en src/test/resources y solo se aplica con el perfil de test (ver
-- spring.flyway.locations en application-test.properties). La V15 de producción
-- siembra el horario real de la cocina —COMIDAS L-V 08:30-15:30, DESAYUNO L-S
-- 07:00-11:00— y esa migración no se toca: es el horario del negocio.
--
-- El problema que resuelve: PedidoWebService.verificarTurno() exige una fila
-- para (tipo_horario, día de hoy) y además que la hora actual caiga dentro de la
-- ventana. Con el seeder de producción, ClienteWebRestTest y PedidoWebServiceTest
-- fallaban con 422 "No hay servicio de recoger disponible hoy" los sábados y
-- domingos, y con "El servicio no está disponible en este momento" fuera de
-- 08:30-15:30 cualquier día. O sea que la suite solo pasaba de lunes a viernes
-- en horario de oficina, y el resultado dependía de cuándo se corriera, no del
-- código.
--
-- Es migración repetible (R__): Flyway las aplica después de todas las
-- versionadas, así que esto pisa a la V15 sin importar el orden.
--
-- No hay índice único en (tipo_horario, dia_semana), así que se borra y se
-- reinserta en vez de hacer UPSERT: deja exactamente una fila por combinación,
-- que es lo que findByTipoHorarioAndDiaSemana() necesita para no reventar con
-- NonUniqueResultException.
DELETE FROM horario_atencion;

INSERT INTO horario_atencion
    (hora_inicio_atencion_comidas, hora_cierre_atencion_comidas, dia_semana, tipo_horario, atendiendo)
VALUES
    ('00:00:00', '23:59:59', 'L', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'M', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'X', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'J', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'V', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'S', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'D', 'DESAYUNO', 1),
    ('00:00:00', '23:59:59', 'L', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'M', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'X', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'J', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'V', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'S', 'COMIDAS',  1),
    ('00:00:00', '23:59:59', 'D', 'COMIDAS',  1);
