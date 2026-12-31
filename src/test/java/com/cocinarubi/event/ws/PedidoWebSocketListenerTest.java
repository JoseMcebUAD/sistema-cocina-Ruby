package com.cocinarubi.event.ws;

import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoWebDeltaDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios del listener STOMP que emite deltas de pedidos WEB.
 * Capa: Event — cubre throttle con coalesce y construcción del payload por tipo.
 *
 * <p>El listener agenda cada broadcast con un debounce configurable; los tests lo
 * bajan a 20 ms para mantenerse rápidos sin volverse flaky. La ventana de espera
 * tras disparar un evento es de ~200 ms, suficiente para que el {@code ScheduledFuture}
 * corra en un hilo en segundo plano sin acoplarse al scheduler del sistema.</p>
 */
@ExtendWith(MockitoExtension.class)
class PedidoWebSocketListenerTest {

    private static final long DEBOUNCE_TEST_MS = 20L;
    private static final long ESPERA_DISPARO_MS = 200L;

    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private PedidoService pedidoService;

    private PedidoWebSocketListener listener;

    @BeforeEach
    void setUp() {
        listener = new PedidoWebSocketListener(messagingTemplate, pedidoService);
        // El @Value se resuelve en runtime Spring; en el test se setea por reflexión.
        ReflectionTestUtils.setField(listener, "debounceMs", DEBOUNCE_TEST_MS);
    }

    @AfterEach
    void tearDown() {
        listener.shutdown();
    }

    @Test
    void impreso_emiteDeltaSinPedidoYSinConsultarService() throws Exception {
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 42));

        Thread.sleep(ESPERA_DISPARO_MS);

        ArgumentCaptor<Object> payloadCap = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/pedido-web/lista"), payloadCap.capture());
        PedidoWebDeltaDTO delta = assertInstanceOf(PedidoWebDeltaDTO.class, payloadCap.getValue());
        assertEquals(TipoEventoWeb.IMPRESO, delta.getTipo());
        assertEquals(42, delta.getIdPedido());
        assertNull(delta.getPedido(), "IMPRESO no debe llevar el DTO del pedido");
        verify(pedidoService, never()).findDtoParaDeltaWeb(42);
    }

    @Test
    void eliminado_emiteDeltaSinPedidoYSinConsultarService() throws Exception {
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ELIMINADO, 7));

        Thread.sleep(ESPERA_DISPARO_MS);

        ArgumentCaptor<Object> payloadCap = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/pedido-web/lista"), payloadCap.capture());
        PedidoWebDeltaDTO delta = assertInstanceOf(PedidoWebDeltaDTO.class, payloadCap.getValue());
        assertEquals(TipoEventoWeb.ELIMINADO, delta.getTipo());
        assertEquals(7, delta.getIdPedido());
        assertNull(delta.getPedido());
        verify(pedidoService, never()).findDtoParaDeltaWeb(any(Integer.class));
    }

    @Test
    void nuevo_cargaDtoViaServiceYLoAdjuntaAlDelta() throws Exception {
        PedidoResponseDTO dto = pedidoResponseDtoFake(99);
        when(pedidoService.findDtoParaDeltaWeb(99)).thenReturn(Optional.of(dto));

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, 99));

        Thread.sleep(ESPERA_DISPARO_MS);

        ArgumentCaptor<Object> payloadCap = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate).convertAndSend(eq("/pedido-web/lista"), payloadCap.capture());
        PedidoWebDeltaDTO delta = (PedidoWebDeltaDTO) payloadCap.getValue();
        assertEquals(TipoEventoWeb.NUEVO, delta.getTipo());
        assertEquals(99, delta.getIdPedido());
        assertEquals(dto, delta.getPedido());
    }

    @Test
    void nuevo_pedidoDesaparecioAntesDelDisparo_noEmiteDeltaYNoRompe() throws Exception {
        when(pedidoService.findDtoParaDeltaWeb(123)).thenReturn(Optional.empty());

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, 123));

        Thread.sleep(ESPERA_DISPARO_MS);

        // Solo sale el contador; nunca el delta de /pedido-web/lista.
        verify(messagingTemplate, never()).convertAndSend(eq("/pedido-web/lista"), any(Object.class));
    }

    @Test
    void coalesce_dosEventosMismoTipoYMismoIdDentroDelDebounce_unSoloBroadcast() throws Exception {
        PedidoResponseDTO dto = pedidoResponseDtoFake(5);
        when(pedidoService.findDtoParaDeltaWeb(5)).thenReturn(Optional.of(dto));

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ACTUALIZADO, 5));
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ACTUALIZADO, 5));
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ACTUALIZADO, 5));

        Thread.sleep(ESPERA_DISPARO_MS);

        verify(messagingTemplate, times(1)).convertAndSend(eq("/pedido-web/lista"), any(Object.class));
    }

    @Test
    void coalesce_tiposDistintosDelMismoPedido_emiteAmbosDeltas() throws Exception {
        // Un NUEVO seguido de un IMPRESO del mismo id no se fusionan: son operaciones
        // distintas y el cliente necesita verlas separadas para no quedar desincronizado.
        PedidoResponseDTO dto = pedidoResponseDtoFake(5);
        when(pedidoService.findDtoParaDeltaWeb(5)).thenReturn(Optional.of(dto));

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, 5));
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 5));

        Thread.sleep(ESPERA_DISPARO_MS);

        verify(messagingTemplate, atLeast(2)).convertAndSend(eq("/pedido-web/lista"), any(Object.class));
    }

    @Test
    void confirmarACocina_loteConNIds_emiteNDeltasIndependientes() throws Exception {
        when(pedidoService.findDtoParaDeltaWeb(1)).thenReturn(Optional.of(pedidoResponseDtoFake(1)));
        when(pedidoService.findDtoParaDeltaWeb(2)).thenReturn(Optional.of(pedidoResponseDtoFake(2)));
        when(pedidoService.findDtoParaDeltaWeb(3)).thenReturn(Optional.of(pedidoResponseDtoFake(3)));

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, List.of(1, 2, 3)));

        Thread.sleep(ESPERA_DISPARO_MS);

        ArgumentCaptor<Object> payloadCap = ArgumentCaptor.forClass(Object.class);
        verify(messagingTemplate, times(3)).convertAndSend(eq("/pedido-web/lista"), payloadCap.capture());
        List<Object> enviados = payloadCap.getAllValues();
        assertFalse(enviados.isEmpty());
        for (Object enviado : enviados) {
            PedidoWebDeltaDTO delta = assertInstanceOf(PedidoWebDeltaDTO.class, enviado);
            assertEquals(TipoEventoWeb.NUEVO, delta.getTipo());
            assertNotNull(delta.getPedido());
        }
    }

    @Test
    void shutdown_conFuturePendiente_noLanzaExcepcion() throws Exception {
        // Publicamos un evento y shutdown inmediatamente: el future agendado debe
        // cancelarse sin propagar excepción al hilo del test, y el executor termina.
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 1));
        listener.shutdown();
        // Un segundo shutdown debería ser no-op.
        listener.shutdown();
    }

    @Test
    void eventoTrasShutdown_capturaRejectedSinEscalar() {
        // Race real: Spring llama a @PreDestroy mientras una transacción todavía
        // está en vuelo y su AFTER_COMMIT dispara onPedidoWebActualizado. El
        // executor.schedule tiraría RejectedExecutionException dentro del compute
        // si no se capturara.
        listener.shutdown();
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 42));
        // Si llegamos acá sin excepción, el bloqueante está resuelto.
    }

    @Test
    void convertAndSend_lanzaExcepcion_hiloSobreviveYProcesaSiguienteEvento() throws Exception {
        // Primera emisión falla; la segunda del mismo hilo del executor debe salir igual.
        doThrow(new RuntimeException("broker down"))
                .doNothing()
                .when(messagingTemplate).convertAndSend(eq("/pedido-web/lista"), any(Object.class));

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 1));
        Thread.sleep(ESPERA_DISPARO_MS);

        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 2));
        Thread.sleep(ESPERA_DISPARO_MS);

        verify(messagingTemplate, times(2)).convertAndSend(eq("/pedido-web/lista"), any(Object.class));
    }

    @Test
    void contador_broadcastUnaSolaVezAunConMultiplesEventos() throws Exception {
        when(pedidoService.contarWebSinImprimir()).thenReturn(5L);

        // Tres eventos distintos dentro del debounce → tres deltas de lista, pero
        // el contador se coalesce bajo una key estable y sale una sola vez.
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 1));
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ELIMINADO, 2));
        listener.onPedidoWebActualizado(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, 3));

        Thread.sleep(ESPERA_DISPARO_MS);

        verify(messagingTemplate, times(1)).convertAndSend(eq("/pedido-web/contador"), any(Object.class));
    }

    private PedidoResponseDTO pedidoResponseDtoFake(int idPedido) {
        // El mapper real construye un objeto complejo; para este test basta con un DTO
        // mínimo que no sea null. Se rellenan los campos obligatorios del constructor.
        return new PedidoResponseDTO(
                idPedido, null, null, null, null, null, null, null, null,
                null, false, false, null,
                List.of(), List.of(), List.of(), List.of(), null, null, null);
    }
}
