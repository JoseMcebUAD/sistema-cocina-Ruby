# WebSocket — Pedidos WEB sin imprimir

Documenta los endpoints STOMP del módulo de pedidos WEB en tiempo real. Permite que la cocina vea los pedidos online apenas llegan, sin necesidad de recargar la página.

---

## Endpoint de conexión HTTP

| Campo | Valor |
|---|---|
| URL | `ws://<host>/todos` |
| Protocolo | STOMP sobre WebSocket |
| Autenticación | Header `Authorization: Bearer <jwt>` en el frame STOMP **CONNECT** (no en el handshake HTTP) |

El handshake HTTP en `/todos` está **permitido sin token** en Spring Security. La autenticación real ocurre en el frame STOMP CONNECT dentro de `JwtChannelInterceptor`.

---

## Roles autorizados

| Rol | Puede conectarse | Puede suscribirse |
|---|---|---|
| `ROLE_JEFA_COCINA` | Sí | Sí |
| `ROLE_COCINA` | Sí | Sí |
| Sin token / rol incorrecto | No (rechazado en CONNECT) | No |

---

## Destinos STOMP

### `/pedido-web/lista`

**Para qué sirve:** Mantiene al cliente sincronizado con la lista de pedidos WEB que aún no han sido impresos. El shape difiere entre el snapshot inicial y los broadcasts posteriores (deltas incrementales).

| Acción | Descripción | Shape del payload |
|---|---|---|
| **Snapshot al suscribirse** | En el momento del `SUBSCRIBE`, el cliente recibe la lista completa actual en un único frame. | `PedidoResponseDTO[]` (array JSON) |
| **Broadcast automático** | Cada vez que un pedido cambia, se emite un **delta por pedido afectado** en lugar de la lista entera. | `PedidoWebDeltaDTO` (objeto) |

El cliente distingue ambos frames por tipo: `Array.isArray(payload)` → snapshot; objeto con campo `tipo` → delta.

#### Shape del delta

```ts
type TipoEventoWebDelta = 'NUEVO' | 'IMPRESO' | 'ELIMINADO' | 'ACTUALIZADO';

interface PedidoWebDeltaDTO {
  tipo: TipoEventoWebDelta;
  idPedido: number;
  /** Poblado solo en NUEVO y ACTUALIZADO. Omitido en IMPRESO y ELIMINADO. */
  pedido?: PedidoResponseDTO;
}
```

| `tipo` | Contenido de `pedido` | Qué hace el cliente |
|---|---|---|
| `NUEVO` | `PedidoResponseDTO` completo | Inserta el pedido en la lista local (idempotente ante reconnect). |
| `IMPRESO` | omitido | Marca el pedido como impreso localmente; no lo remueve. |
| `ELIMINADO` | omitido | Filtra el pedido de la lista local. |
| `ACTUALIZADO` | `PedidoResponseDTO` completo | Reemplaza el pedido si ya está en la lista local; lo ignora si no. |

#### Throttle con coalesce

El listener agenda cada broadcast con un **debounce de 300 ms** (configurable vía `cocinarubi.ws.pedido-web.debounce-ms`) por key `(tipo, idPedido)`. Un burst de N eventos del mismo par colapsa en un único frame, lo que protege contra reintentos agresivos de webhooks (p. ej. MercadoPago) y contra operaciones rápidas sobre el mismo pedido. El contador se coalesce bajo una key global y sale como máximo una vez por ventana de debounce.

---

### `/pedido-web/contador`

**Para qué sirve:** Muestra cuántos pedidos WEB están pendientes de impresión. Útil para badges o indicadores numéricos en la UI sin parsear la lista completa.

| Acción | Descripción |
|---|---|
| **Snapshot al suscribirse** | El cliente recibe el conteo actual en el instante de la suscripción. |
| **Broadcast automático** | Se actualiza en los mismos eventos que `/pedido-web/lista` (siempre se envían juntos). |

**Tipo de payload:** `long` (número entero)

---

## Prefijos de destino

| Prefijo | Uso |
|---|---|
| `/app/...` | Mensajes del cliente hacia el servidor (no se usa en este módulo) |
| `/pedido-web/...` | Canal del broker → cliente (broadcasts y snapshots) |

---

## Triggers de broadcast

Un broadcast a `/pedido-web/lista` (como delta) y a `/pedido-web/contador` se dispara automáticamente tras confirmar cualquiera de estas operaciones:

| Origen del evento | Condición | `tipo` del delta |
|---|---|---|
| Scheduler `PedidoWebService.confirmarACocina` | Lote de pedidos WEB sale de la ventana de prórroga de 3 min | `NUEVO` (un delta por pedido del lote) |
| `PATCH /pedido/{id}/marcar-impreso` | El pedido es WEB | `IMPRESO` |
| `DELETE /pedido/{id}` | El pedido era WEB y no estaba impreso | `ELIMINADO` |
| `PATCH /pedido/{id}/metodo-pago` | El pedido es WEB | `ACTUALIZADO` |
| Webhook MercadoPago → `aplicarAprobacionPedido` | Pago aprobado de un pedido WEB | `ACTUALIZADO` |

> El `POST /pedido` ya no dispara un broadcast directo: el pedido entra en ventana de prórroga de 3 min (`confirmadoCocinaEn IS NULL`) y recién aparece en la cola cuando el scheduler lo libera, con delta `NUEVO`.

> El broadcast ocurre **después del commit** de la transacción (`@TransactionalEventListener(AFTER_COMMIT)`), garantizando que el cliente nunca ve datos de una transacción que pueda revertirse.

---

## Flujo desde el cliente

```
1. Conectar al WebSocket
   CONNECT
   Authorization: Bearer eyJ...

2. Suscribirse a la lista (recibe snapshot inmediato)
   SUBSCRIBE /pedido-web/lista

3. Suscribirse al contador (recibe snapshot inmediato)
   SUBSCRIBE /pedido-web/contador

4. Esperar broadcasts automáticos
   ← MESSAGE /pedido-web/lista    [{ idPedido: 1, ... }, { idPedido: 2, ... }]   ← snapshot inicial
   ← MESSAGE /pedido-web/lista    { "tipo": "NUEVO", "idPedido": 3, "pedido": { ... } }
   ← MESSAGE /pedido-web/lista    { "tipo": "IMPRESO", "idPedido": 3 }
   ← MESSAGE /pedido-web/contador 2
```

---

## Archivos involucrados

| Archivo | Responsabilidad |
|---|---|
| [config/ws/WebSocketConfig.java](../src/main/java/com/cocinarubi/config/ws/WebSocketConfig.java) | Configura broker, endpoint `/todos` y registra el interceptor JWT |
| [config/ws/TomcatWebSocketConfig.java](../src/main/java/com/cocinarubi/config/ws/TomcatWebSocketConfig.java) | Registra el contenedor WebSocket de Tomcat para compatibilidad con OkHttp |
| [security/ws/JwtChannelInterceptor.java](../src/main/java/com/cocinarubi/presentation/security/ws/JwtChannelInterceptor.java) | Valida JWT en CONNECT y verifica rol en SUBSCRIBE/SEND |
| [event/ws/PedidoWebActualizadoEvent.java](../src/main/java/com/cocinarubi/event/ws/PedidoWebActualizadoEvent.java) | Evento de dominio: lleva `TipoEventoWeb` + `idsPedidos` para los deltas |
| [event/ws/TipoEventoWeb.java](../src/main/java/com/cocinarubi/event/ws/TipoEventoWeb.java) | Enum con los 4 tipos de delta (NUEVO, IMPRESO, ELIMINADO, ACTUALIZADO) |
| [event/ws/PedidoWebSocketListener.java](../src/main/java/com/cocinarubi/event/ws/PedidoWebSocketListener.java) | Escucha post-commit, agenda el broadcast con debounce de 300 ms y emite deltas |
| [presentation/dto/response/PedidoWebDeltaDTO.java](../src/main/java/com/cocinarubi/presentation/dto/response/PedidoWebDeltaDTO.java) | Contrato del mensaje incremental |
| [controller/sockets/WsPedidoWebController.java](../src/main/java/com/cocinarubi/presentation/controller/sockets/WsPedidoWebController.java) | Entrega el snapshot inicial al suscribirse (shape distinto al delta) |
| [domain/service/PedidoService.java](../src/main/java/com/cocinarubi/domain/service/PedidoService.java) | Publica eventos con tipo correcto; `findDtoParaDeltaWeb` usa `@EntityGraph` para evitar N+1 |
| [domain/service/web/PedidoWebService.java](../src/main/java/com/cocinarubi/domain/service/web/PedidoWebService.java) | `confirmarACocina` publica un solo evento con los N ids del lote (tipo `NUEVO`) |
| [domain/service/MercadoPagoService.java](../src/main/java/com/cocinarubi/domain/service/MercadoPagoService.java) | Webhook aprobado publica delta `ACTUALIZADO` |
| [dao/PedidoRepository.java](../src/main/java/com/cocinarubi/dao/PedidoRepository.java) | `findByIdConRelaciones` con `@EntityGraph` para el delta sin N+1 |
