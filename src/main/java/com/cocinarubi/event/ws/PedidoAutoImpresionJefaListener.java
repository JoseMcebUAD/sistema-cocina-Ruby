package com.cocinarubi.event.ws;

import com.cocinarubi.DBConstants.TipoEntidadImpresion;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.service.SesionUnicaJefaService;
import com.cocinarubi.domain.service.impresion.ImpresoraService;
import com.cocinarubi.presentation.dto.request.ImpresionRequestDTO;
import com.cocinarubi.presentation.dto.response.pedido.EscPosBytesDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Optional;

/**
 * Escucha pedidos WEB+EFECTIVO confirmados y los envía automáticamente a la impresora
 * del dispositivo JEFA via STOMP, solo cuando hay una sesión JEFA activa.
 * Capa: Event — puente entre dominio y transporte WebSocket para auto-impresión.
 *
 * <p>Usa {@code AFTER_COMMIT} para garantizar que los bytes ESC/POS se generan
 * sobre datos ya persistidos. Si no hay sesión JEFA activa, el evento se ignora.</p>
 */
@Component
public class PedidoAutoImpresionJefaListener {

    private static final Logger log = LoggerFactory.getLogger(PedidoAutoImpresionJefaListener.class);
    public static final String DESTINO_JEFA = "/jefa/auto-impresion";

    private final SesionUnicaJefaService sesionUnicaJefaService;
    private final ImpresoraService impresoraService;
    private final SimpMessagingTemplate messagingTemplate;
    private final PedidoRepository pedidoRepository;

    public PedidoAutoImpresionJefaListener(SesionUnicaJefaService sesionUnicaJefaService,
                                            ImpresoraService impresoraService,
                                            SimpMessagingTemplate messagingTemplate,
                                            PedidoRepository pedidoRepository) {
        this.sesionUnicaJefaService = sesionUnicaJefaService;
        this.impresoraService = impresoraService;
        this.messagingTemplate = messagingTemplate;
        this.pedidoRepository = pedidoRepository;
    }

    /**
     * Genera los bytes ESC/POS del pedido y los envía al tópico JEFA si hay sesión activa.
     * Si no hay JEFA conectada, el evento se ignora silenciosamente.
     *
     * <p>Antes de emitir, relee el pedido para evitar un doble ticket cuando la cocina
     * imprimió manualmente dentro de la ventana de auto-impresión. Como corre en
     * {@code AFTER_COMMIT}, cualquier {@code marcarImpreso} ya commiteado es visible aquí.</p>
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPedidoEfectivoWeb(PedidoAutoImpresionJefaEvent event) {
        if (!sesionUnicaJefaService.hayJefaActiva()) {
            log.debug("Auto-impresion omitida: no hay sesion JEFA activa (idPedido={})", event.getIdPedido());
            return;
        }

        // PedidoRepository: relectura post-commit para descartar pedidos ya impresos manualmente
        Optional<Pedido> pedidoOpt = pedidoRepository.findById(event.getIdPedido());
        if (pedidoOpt.isEmpty() || pedidoOpt.get().isImpreso()) {
            log.debug("Auto-impresion omitida: pedido {} ya impreso o no encontrado", event.getIdPedido());
            return;
        }

        log.debug("Auto-impresion JEFA: generando ESC/POS para idPedido={}", event.getIdPedido());
        // ImpresoraService: genera bytes ESC/POS y los codifica en base64
        EscPosBytesDTO escPos = impresoraService.imprimir(
                new ImpresionRequestDTO(event.getIdPedido(), TipoEntidadImpresion.PEDIDO));
        messagingTemplate.convertAndSend(DESTINO_JEFA, escPos);
    }
}
