package com.cocinarubi.presentation.controller.sockets;

import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.stereotype.Controller;

import java.util.List;

/**
 * Entrega el estado inicial de pedidos WEB al cliente en el momento de la suscripción.
 * Capa: Controller — snapshot STOMP (no broadcast).
 *
 * <p>El valor de retorno de {@code @SubscribeMapping} se envía directamente al
 * suscriptor como frame MESSAGE privado, sin pasar por el broker. Esto asegura
 * que el cliente tenga datos actuales desde el primer instante, antes de que
 * llegue cualquier broadcast posterior.</p>
 *
 * <p>El shape del snapshot debe coincidir con el del broadcast de
 * {@code PedidoWebSocketListener} (array plano de {@code PedidoResponseDTO}):
 * el cliente mobile usa un solo handler que distingue por {@code Array.isArray},
 * y envolver el snapshot en un objeto rompía la carga inicial.</p>
 */
@Controller
public class WsPedidoWebController {

    private final PedidoService pedidoService;

    public WsPedidoWebController(PedidoService pedidoService) {
        this.pedidoService = pedidoService;
    }

    /** Lista completa de pedidos WEB sin imprimir del día actual. */
    @SubscribeMapping("/pedido-web/lista")
    public List<PedidoResponseDTO> snapshotLista() {
        return pedidoService.findWebSinImprimir();
    }

    /** Conteo de pedidos WEB sin imprimir al momento de suscribirse. */
    @SubscribeMapping("/pedido-web/contador")
    public long snapshotContador() {
        return pedidoService.contarWebSinImprimir();
    }
}
