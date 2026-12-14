package com.cocinarubi.event.web;

import com.cocinarubi.dao.PedidoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Asocia en bloque los pedidos de un dispositivo a la cuenta web que acaba de
 * registrarse o autenticarse.
 * Capa: Event — puente entre el momento del registro/login y la persistencia de la asociación.
 *
 * <p>Usa {@code AFTER_COMMIT} para garantizar que la cuenta ya fue persistida antes de
 * intentar vincular sus pedidos. {@code REQUIRES_NEW} abre una nueva transacción
 * independiente, ya que la original habrá cerrado al momento de ejecutar el listener.</p>
 */
@Component
public class AsociarPedidosListener {

    private static final Logger log = LoggerFactory.getLogger(AsociarPedidosListener.class);

    private final PedidoRepository pedidoRepository;

    public AsociarPedidosListener(PedidoRepository pedidoRepository) {
        this.pedidoRepository = pedidoRepository;
    }

    /**
     * Ejecuta el bulk UPDATE que reclama para {@code idUsuarioWeb} los pedidos del dispositivo
     * que aún no tienen cuenta asignada. Los pedidos ya reclamados por otra cuenta no se tocan.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onRegistroOLogin(AsociarPedidosEvent event) {
        int afectados = pedidoRepository.asociarPedidosAUsuarioWeb(
                event.getUuidCliente(), event.getIdUsuarioWeb());
        log.debug("Pedidos asociados a cuenta {}: {} filas (uuidCliente={})",
                event.getIdUsuarioWeb(), afectados, event.getUuidCliente());
    }
}
