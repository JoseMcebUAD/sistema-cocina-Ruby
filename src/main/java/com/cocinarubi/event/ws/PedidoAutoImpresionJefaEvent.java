package com.cocinarubi.event.ws;

import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando un pedido WEB requiere auto-impresión en el dispositivo
 * JEFA. Capa: Event — señal para que el listener dispare la auto-impresión.
 *
 * <p>Se publica en dos puntos del flujo:
 * <ul>
 *   <li>Al sellar la ventana de edición en {@code VentanaConfirmacionScheduler}
 *       para pedidos EFECTIVO (ya pagados desde el inicio).</li>
 *   <li>Al confirmar el pago en {@code MercadoPagoService.aplicarAprobacionPedido}
 *       para pedidos MERCADO_PAGO (HU105 / card 105 — alinea la auto-impresión
 *       MP con la EFECTIVO para evitar fricción operativa diaria).</li>
 * </ul>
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
