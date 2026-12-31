package com.cocinarubi.event.ws;

/**
 * Tipo de cambio que un {@link PedidoWebActualizadoEvent} describe sobre un pedido
 * del canal WEB. Define la forma del {@code PedidoWebDeltaDTO} que el listener
 * emite por STOMP: {@code NUEVO} y {@code ACTUALIZADO} llevan el pedido completo,
 * {@code IMPRESO} y {@code ELIMINADO} solo su id.
 */
public enum TipoEventoWeb {
    /** El pedido WEB entra a la lista de pendientes (confirmado a cocina). */
    NUEVO,
    /** El pedido WEB fue marcado como impreso y sale de la lista de pendientes. */
    IMPRESO,
    /** El pedido WEB sin imprimir fue eliminado y sale de la lista. */
    ELIMINADO,
    /** Cambió un campo del pedido pero sigue (o no estaba) en la lista: el cliente decide. */
    ACTUALIZADO
}
