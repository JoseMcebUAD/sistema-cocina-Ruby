# Cocina rubi POS

Sistema de Punto de Venta (POS) para cocina economica desarrollado en Java.

## Descripcion

Cocina rubi POS es una aplicacion de escritorio diseñada para gestionar las operaciones diarias de una cocina economica. Permite administrar ordenes de diferentes tipos, controlar mesas, gestionar clientes y generar tickets de venta. así como

## Integracion con MercadoPago

El backend expone pagos online via MercadoPago Checkout Pro. Credenciales requeridas:

| Variable | Donde obtenerla | Proposito |
|---|---|---|
| `MP_ACCESS_TOKEN` | https://www.mercadopago.com.mx/developers (tu aplicacion > Credenciales) | Access token (TEST-... en sandbox, APP_USR-... en prod) |
| `MP_PUBLIC_KEY` | Mismo panel que el access token | Public key (reservada para integraciones Bricks en el front) |
| `MP_WEBHOOK_SECRET` | Panel > Webhooks > "Clave secreta" al dar de alta la URL | Secreto HMAC para validar `x-signature` de los webhooks |
| `MP_NOTIFICATION_URL` | Debe apuntar al endpoint publico `/webhooks/mercadopago` | Ej: `https://api.cocinarubi.com/webhooks/mercadopago` |
| `MP_BACK_URL_BASE` | Dominio del carrito web sin trailing slash | Ej: `https://carrito.cocinarubi.com`. El backend concatena `/confirmacion`. |

### Configuracion en Dokploy

1. Abrir la aplicacion en Dokploy > pestaña Environment.
2. Agregar las 5 variables anteriores como "Service Environment Variables" (no como secrets del repo — Dokploy las inyecta al contenedor).
3. Rebuild + redeploy para que el contenedor las tome.
4. Verificar en logs al arrancar: `MercadoPago: SDK configurado (webhook-secret presente, notification-url presente)`.

### Configuracion en GitHub Secrets (CI)

Solo si el pipeline necesita las credenciales para correr tests de integracion contra sandbox:

1. Repo > Settings > Secrets and variables > Actions > New repository secret.
2. Crear `MP_ACCESS_TOKEN` con el token de sandbox (nunca el de prod).
3. En `.github/workflows/<pipeline>.yml` mapear como env del job.

### Dar de alta el webhook en MP

1. Panel de MP > Webhooks > URL de notificacion > agregar `https://api.cocinarubi.com/webhooks/mercadopago`.
2. Seleccionar solo el evento `payment`.
3. Copiar la "Clave secreta" generada a `MP_WEBHOOK_SECRET` en Dokploy.
