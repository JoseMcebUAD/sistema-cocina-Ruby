package com.cocinarubi.event.ws;

import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando un pedido WEB con método de pago EFECTIVO es guardado.
 * Capa: Event — señal para que el listener dispare la auto-impresión en el dispositivo JEFA.
 *
 * <p>Solo se publica si existe una sesión JEFA activa al momento del listener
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
