package com.cocinarubi.event.ws;

import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando un pedido WEB requiere auto-impresión en el dispositivo
 * JEFA. Capa: Event — señal para que el listener dispare la auto-impresión.
 *
 * <p>Se publica en un único punto del flujo:
 * {@code PedidoWebService.confirmarACocina}, invocado por
 * {@code VentanaConfirmacionScheduler} al sellar la ventana de edición del cliente.
 * Aplica a pedidos EFECTIVO (ya pagados desde el inicio) y MERCADO_PAGO (pagados
 * por webhook; HU37 alinea el momento de impresión con la confirmación a cocina
 * para que el ticket y el pedido lleguen a la cola al mismo tiempo).</p>
 *
 * <p>Solo imprime si existe una sesión JEFA activa al momento del listener
 * ({@link PedidoAutoImpresionJefaListener}). La decisión de imprimir se delega al
 * listener para mantener el servicio de pedidos libre de dependencias de impresión.</p>
 */
public class PedidoAutoImpresionJefaEvent extends ApplicationEvent {

    private final int idPedido;

    public PedidoAutoImpresionJefaEvent(Object source, int idPedido) {
        super(source);
        this.idPedido = idPedido;
    }

    public int getIdPedido() {
        return idPedido;
    }
}
