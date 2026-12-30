package com.jefa;

import com.cocinarubi.DBConstants.TipoEntidadImpresion;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.service.SesionUnicaJefaService;
import com.cocinarubi.domain.service.impresion.ImpresoraService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaListener;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.ImpresionRequestDTO;
import com.cocinarubi.presentation.dto.response.pedido.EscPosBytesDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PedidoAutoImpresionJefaListenerTest {

    @Mock private SesionUnicaJefaService sesionUnicaJefaService;
    @Mock private ImpresoraService impresoraService;
    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private PedidoRepository pedidoRepository;

    @InjectMocks
    private PedidoAutoImpresionJefaListener listener;

    @Test
    @DisplayName("Sin JEFA activa — no imprime ni envía STOMP")
    void cuandoNoHayJefaActiva_noImprimeNiEnvia() {
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(false);

        listener.onPedidoEfectivoWeb(eventoConId(42));

        verify(impresoraService, never()).imprimir(any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), (Object) any());
        verify(pedidoRepository, never()).findById(any());
    }

    @Test
    @DisplayName("JEFA activa — llama a imprimir con el ID y tipo PEDIDO correctos")
    void cuandoHayJefaActiva_imprimeConArgumentosCorrectos() {
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(true);
        when(pedidoRepository.findById(99)).thenReturn(Optional.of(pedidoNoImpreso()));
        when(impresoraService.imprimir(any())).thenReturn(new EscPosBytesDTO("base64data"));

        listener.onPedidoEfectivoWeb(eventoConId(99));

        ArgumentCaptor<ImpresionRequestDTO> captor = ArgumentCaptor.forClass(ImpresionRequestDTO.class);
        verify(impresoraService).imprimir(captor.capture());
        assertEquals(99, captor.getValue().getId());
        assertEquals(TipoEntidadImpresion.PEDIDO, captor.getValue().getTipo());
    }

    @Test
    @DisplayName("JEFA activa — envía el DTO ESC/POS al tópico /jefa/auto-impresion")
    void cuandoHayJefaActiva_enviaAlTopicoJefa() {
        EscPosBytesDTO escPos = new EscPosBytesDTO("base64data");
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(true);
        when(pedidoRepository.findById(7)).thenReturn(Optional.of(pedidoNoImpreso()));
        when(impresoraService.imprimir(any())).thenReturn(escPos);

        listener.onPedidoEfectivoWeb(eventoConId(7));

        verify(messagingTemplate).convertAndSend(
                PedidoAutoImpresionJefaListener.DESTINO_JEFA, escPos);
    }

    @Test
    @DisplayName("Impresora falla — la excepción se propaga sin silenciarse")
    void cuandoImpresoraFalla_excepcionPropaga() {
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(true);
        when(pedidoRepository.findById(5)).thenReturn(Optional.of(pedidoNoImpreso()));
        when(impresoraService.imprimir(any()))
                .thenThrow(new BusinessException("Error ESC/POS", HttpStatus.INTERNAL_SERVER_ERROR));

        assertThrows(BusinessException.class,
                () -> listener.onPedidoEfectivoWeb(eventoConId(5)));

        verify(messagingTemplate, never()).convertAndSend(anyString(), (Object) any());
    }

    @Test
    @DisplayName("Pedido ya impreso manualmente — guard descarta, no imprime ni envía STOMP")
    void cuandoPedidoYaImpreso_jefaActiva_noImprimeNiEnvia() {
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(true);
        when(pedidoRepository.findById(123)).thenReturn(Optional.of(pedidoImpreso()));

        listener.onPedidoEfectivoWeb(eventoConId(123));

        verify(impresoraService, never()).imprimir(any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), (Object) any());
    }

    @Test
    @DisplayName("Pedido no encontrado en BD — guard descarta, no imprime ni envía STOMP")
    void cuandoPedidoNoEncontrado_noImprimeNiEnvia() {
        when(sesionUnicaJefaService.hayJefaActiva()).thenReturn(true);
        when(pedidoRepository.findById(404)).thenReturn(Optional.empty());

        listener.onPedidoEfectivoWeb(eventoConId(404));

        verify(impresoraService, never()).imprimir(any());
        verify(messagingTemplate, never()).convertAndSend(anyString(), (Object) any());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private PedidoAutoImpresionJefaEvent eventoConId(int idPedido) {
        return new PedidoAutoImpresionJefaEvent(this, idPedido);
    }

    private Pedido pedidoNoImpreso() {
        Pedido p = new Pedido();
        p.setImpreso(false);
        return p;
    }

    private Pedido pedidoImpreso() {
        Pedido p = new Pedido();
        p.setImpreso(true);
        return p;
    }
}
