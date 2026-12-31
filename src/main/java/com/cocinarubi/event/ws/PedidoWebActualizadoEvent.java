package com.cocinarubi.event.ws;

import org.springframework.context.ApplicationEvent;

import java.util.List;

/**
 * Evento publicado cada vez que la lista de pedidos WEB sin imprimir cambia.
 * Capa: Event — desacopla la lógica de negocio del transporte WebSocket.
 *
 * <p>Los consumidores de este evento ({@link PedidoWebSocketListener}) construyen
 * deltas por STOMP solo después de que la transacción confirma, gracias a
 * {@code @TransactionalEventListener(AFTER_COMMIT)}.</p>
 *
 * <p>El evento carga el {@link TipoEventoWeb} y la lista de {@code idsPedidos}
 * afectados. Permite emitir un delta puntual por pedido en lugar de rehidratar
 * la lista completa en cada cambio ({@code confirmarACocina} publica un único
 * evento con los N ids del batch; el listener emite un delta por id).</p>
 */
public class PedidoWebActualizadoEvent extends ApplicationEvent {

    private final TipoEventoWeb tipo;
    private final List<Integer> idsPedidos;

    public PedidoWebActualizadoEvent(Object source, TipoEventoWeb tipo, List<Integer> idsPedidos) {
        super(source);
        this.tipo = tipo;
        // Copia defensiva: el listener consume en otro hilo (debounce) y el caller puede mutar.
        this.idsPedidos = List.copyOf(idsPedidos);
    }

    public PedidoWebActualizadoEvent(Object source, TipoEventoWeb tipo, int idPedido) {
        this(source, tipo, List.of(idPedido));
    }

    public TipoEventoWeb getTipo() {
        return tipo;
    }

    public List<Integer> getIdsPedidos() {
        return idsPedidos;
    }
}
