package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.event.ws.TipoEventoWeb;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Mensaje incremental del tópico STOMP {@code /pedido-web/lista}.
 * Capa: DTO — contrato de transporte entre backend y clientes operativos (mobile).
 *
 * <p>Reemplaza el broadcast de la lista completa en cada cambio. El snapshot
 * inicial de {@code @SubscribeMapping} sigue siendo {@code PedidoResponseDTO[]}:
 * el cliente distingue ambos por tipo ({@code Array.isArray} → snapshot;
 * objeto con campo {@code tipo} → delta).</p>
 *
 * <p>Convención de contenido según {@link TipoEventoWeb}:
 * <ul>
 *   <li>{@code NUEVO} / {@code ACTUALIZADO}: {@code pedido} viene poblado.</li>
 *   <li>{@code IMPRESO} / {@code ELIMINADO}: {@code pedido} viaja {@code null} y
 *       se omite del JSON gracias a {@code @JsonInclude(NON_NULL)}; el cliente
 *       aplica el patch usando solo {@code idPedido}.</li>
 * </ul>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PedidoWebDeltaDTO {

    private final TipoEventoWeb tipo;
    private final int idPedido;
    private final PedidoResponseDTO pedido;

    public PedidoWebDeltaDTO(TipoEventoWeb tipo, int idPedido, PedidoResponseDTO pedido) {
        this.tipo = tipo;
        this.idPedido = idPedido;
        this.pedido = pedido;
    }

    public TipoEventoWeb getTipo() {
        return tipo;
    }

    public int getIdPedido() {
        return idPedido;
    }

    public PedidoResponseDTO getPedido() {
        return pedido;
    }
}
