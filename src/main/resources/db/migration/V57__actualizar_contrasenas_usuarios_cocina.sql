SET NAMES utf8mb4;

-- Resetea contraseña de usuarios COCINA a '4321' (bcrypt $2a$12$)
-- para que los tests de integración usen credenciales conocidas.
UPDATE usuario
SET contrasena = '$2a$12$IM4hWffsGjD83hUG2hBJ.OWA5zoP7CAYghMBlYpn98p4kF8bVN6Z.'
WHERE nombre_usuario IN ('ana', 'pedro');
