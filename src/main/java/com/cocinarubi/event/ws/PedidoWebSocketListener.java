package com.cocinarubi.event.ws;

import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoWebDeltaDTO;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Escucha cambios en pedidos WEB y hace broadcast via STOMP.
 * Capa: Event — puente entre dominio y transporte WebSocket.
 *
 * <p>Usa {@code AFTER_COMMIT} para garantizar que el cliente nunca recibe datos
 * de una transacción que luego hizo rollback.</p>
 *
 * <p><b>Deltas en lugar de lista completa</b>: emite un {@link PedidoWebDeltaDTO}
 * por pedido afectado. El snapshot inicial de {@code @SubscribeMapping} sigue
 * siendo la lista completa; a partir de ahí los clientes aplican patches locales.
 * El payload promedio pasa de ~N KB (lista) a ~40 B ({@code IMPRESO}/{@code ELIMINADO})
 * o al tamaño de un solo pedido ({@code NUEVO}/{@code ACTUALIZADO}).</p>
 *
 * <p><b>Throttle con coalesce por (tipo, idPedido)</b>: cada broadcast se agenda a
 * {@code cocinarubi.ws.pedido-web.debounce-ms} (default 300 ms) y se cancela si
 * llega otro evento del mismo par antes del disparo. Protege contra bursts de webhook (p. ej. reintentos agresivos de
 * MercadoPago) y contra operaciones rápidas sobre el mismo pedido.</p>
 */
@Component
public class PedidoWebSocketListener {

    private static final Logger log = LoggerFactory.getLogger(PedidoWebSocketListener.class);
    private static final String DESTINO_LISTA = "/pedido-web/lista";
    private static final String DESTINO_CONTADOR = "/pedido-web/contador";

    private final SimpMessagingTemplate messagingTemplate;
    private final PedidoService pedidoService;
    private final ScheduledExecutorService executor;
    // Key = tipo + ":" + idPedido. Si llega un evento del mismo par antes del disparo, se cancela.
    private final ConcurrentHashMap<String, ScheduledFuture<?>> pendientes = new ConcurrentHashMap<>();

    @Value("${cocinarubi.ws.pedido-web.debounce-ms:300}")
    private long debounceMs;

    public PedidoWebSocketListener(SimpMessagingTemplate messagingTemplate,
                                   PedidoService pedidoService) {
        this.messagingTemplate = messagingTemplate;
        this.pedidoService = pedidoService;
        // Un solo hilo serializa el orden de emisión sin locks adicionales.
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ws-pedido-web-throttle");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Encola un delta por cada id afectado y agenda el broadcast con coalesce.
     * Un evento con N ids (típicamente {@code confirmarACocina}) genera N deltas
     * independientes — no se agrupan en un solo frame porque el contrato del
     * cliente mobile es "un delta por pedido".
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPedidoWebActualizado(PedidoWebActualizadoEvent event) {
        TipoEventoWeb tipo = event.getTipo();
        for (Integer idPedido : event.getIdsPedidos()) {
            agendarDelta(tipo, idPedido);
        }
        // El contador refleja la lista completa; se reagenda bajo la misma key estable
        // para que un burst no produzca N broadcasts del contador.
        agendarContador();
    }

    private void agendarDelta(TipoEventoWeb tipo, int idPedido) {
        String key = tipo.name() + ":" + idPedido;
        // compute es atómico: dos AFTER_COMMIT concurrentes para el mismo par no pueden
        // dejar un ScheduledFuture huérfano sin cancelar. put+cancel no da esa garantía.
        pendientes.compute(key, (k, previo) -> {
            if (previo != null) {
                previo.cancel(false);
            }
            // Si Spring llamó a @PreDestroy mientras una transacción todavía estaba
            // en vuelo, el AFTER_COMMIT puede dispararse con el executor ya apagado.
            // Devolver null acá descarta la entrada del mapa; la excepción no escala
            // al hilo de la transacción.
            try {
                return executor.schedule(
                        () -> emitirDelta(k, tipo, idPedido), debounceMs, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException ex) {
                log.debug("Executor apagado, descartando delta key={}", k);
                return null;
            }
        });
    }

    private void agendarContador() {
        String key = "contador";
        pendientes.compute(key, (k, previo) -> {
            if (previo != null) {
                previo.cancel(false);
            }
            try {
                return executor.schedule(this::emitirContador, debounceMs, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException ex) {
                log.debug("Executor apagado, descartando broadcast de contador");
                return null;
            }
        });
    }

    private void emitirDelta(String key, TipoEventoWeb tipo, int idPedido) {
        try {
            PedidoWebDeltaDTO delta = construirDelta(tipo, idPedido);
            if (delta != null) {
                messagingTemplate.convertAndSend(DESTINO_LISTA, delta);
            }
        } catch (Exception e) {
            // El throttle corre en un hilo aparte: si una excepción escapa el hilo muere
            // y los deltas siguientes se pierden en silencio. Loggear y tragar.
            log.warn("Fallo al emitir delta STOMP tipo={} idPedido={}", tipo, idPedido, e);
        } finally {
            // El remove va al final: si un evento del mismo par llega mientras
            // convertAndSend está corriendo (broker lento), que se coalesce con
            // nuestra entrada en lugar de programar un disparo paralelo.
            pendientes.remove(key);
        }
    }

    private void emitirContador() {
        try {
            messagingTemplate.convertAndSend(DESTINO_CONTADOR, pedidoService.contarWebSinImprimir());
        } catch (Exception e) {
            log.warn("Fallo al emitir contador STOMP pedido-web", e);
        } finally {
            pendientes.remove("contador");
        }
    }

    private PedidoWebDeltaDTO construirDelta(TipoEventoWeb tipo, int idPedido) {
        switch (tipo) {
            case IMPRESO:
            case ELIMINADO:
                // El cliente aplica el patch usando solo idPedido; no se accede a la BD.
                return new PedidoWebDeltaDTO(tipo, idPedido, null);
            case NUEVO:
            case ACTUALIZADO:
                Optional<PedidoResponseDTO> dto = pedidoService.findDtoParaDeltaWeb(idPedido);
                if (dto.isEmpty()) {
                    // Pedido borrado entre el commit y el disparo del throttle: silencio.
                    log.debug("Delta {} para idPedido={} descartado: el pedido ya no existe", tipo, idPedido);
                    return null;
                }
                return new PedidoWebDeltaDTO(tipo, idPedido, dto.get());
            default:
                log.warn("TipoEventoWeb no manejado: {}", tipo);
                return null;
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
