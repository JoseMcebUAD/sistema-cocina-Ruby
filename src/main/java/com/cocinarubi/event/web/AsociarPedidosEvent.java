package com.cocinarubi.event.web;

import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando un cliente web se registra o inicia sesión con cuenta,
 * indicando que los pedidos del dispositivo ({@code uuidCliente}) deben asociarse
 * a la cuenta ({@code idUsuarioWeb}).
 * Capa: Event — señal para que {@link AsociarPedidosListener} ejecute el bulk UPDATE.
 *
 * <p>Solo los pedidos aún sin cuenta asignada ({@code id_usuario_web IS NULL}) se
 * reasignan, garantizando que pedidos ya reclamados no cambien de dueño (CA3).</p>
 */
public class AsociarPedidosEvent extends ApplicationEvent {

    private final String uuidCliente;
    private final Integer idUsuarioWeb;

    public AsociarPedidosEvent(Object source, String uuidCliente, Integer idUsuarioWeb) {
        super(source);
        this.uuidCliente = uuidCliente;
        this.idUsuarioWeb = idUsuarioWeb;
    }

    public String getUuidCliente() {
        return uuidCliente;
    }

    public Integer getIdUsuarioWeb() {
        return idUsuarioWeb;
    }
}
