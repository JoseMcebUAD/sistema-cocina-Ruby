package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.config.MercadoPagoProperties;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * HU107 — Elimina pedidos MercadoPago abandonados que nunca llegaron a
 * confirmarse. Capa: Service — orquestación temporal.
 *
 * <p>Los pedidos MP se crean ANTES del redirect a Checkout Pro; si el cliente
 * nunca completa el pago, el registro queda en la tabla indefinidamente con
 * {@code pagado=false} y {@code confirmadoCocinaEn=NULL}. La preference de MP
 * expira sola a los 30 min, pero el pedido se acumula como basura y aparece
 * en el historial del cliente como "esperando pago" para siempre.</p>
 *
 * <p>Este scheduler corre cada 30 minutos y elimina (hard delete) pedidos MP
 * creados hace más de {@code mercadopago.abandono-horas} horas (default 5).
 * Si en el futuro se implementa soft-delete a nivel de dominio (HU35), este
 * scheduler debe migrar a {@code setCanceladoEn + save} en la misma iteración;
 * ver el TODO en {@link #limpiarAbandonados()}.</p>
 *
 * <p>Si en el futuro se introduce Fase 3 (carrito pre-pedido donde los
 * registros solo nacen pagados), este scheduler queda obsoleto.</p>
 */
@Component
public class MercadoPagoAbandonadosScheduler {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoAbandonadosScheduler.class);
    private static final long INTERVALO_MS = 30L * 60L * 1000L;

    private final PedidoRepository pedidoRepository;
    private final MercadoPagoProperties mpProperties;

    public MercadoPagoAbandonadosScheduler(PedidoRepository pedidoRepository,
                                           MercadoPagoProperties mpProperties) {
        this.pedidoRepository = pedidoRepository;
        this.mpProperties = mpProperties;
    }

    /**
     * Ejecuta cada 30 min. Calcula el límite temporal con la zona Mérida
     * (consistente con el resto de los schedulers) y borra en bloque los
     * pedidos MP abandonados.
     *
     * <p>Logging: por cada eliminación se registra {@code idPedido},
     * {@code uuidCliente}, {@code precioFinalOrden} y {@code fechaExpedicionPedido}
     * para auditoría posterior (los registros se pierden con el hard delete).</p>
     */
    @Scheduled(fixedDelay = INTERVALO_MS)
    @Transactional
    public void limpiarAbandonados() {
        int horas = mpProperties.getAbandonoHoras();
        // Guardrail de configuración: un valor <= 0 convertiría el límite en
        // "ahora o después", eliminando pedidos MP recién creados cuyo cliente
        // aún está en Checkout Pro. Preferimos abortar y loggear antes que
        // destruir datos.
        if (horas <= 0) {
            log.warn("MercadoPagoAbandonadosScheduler: abandono-horas={} es inválido (debe ser >= 1); saltando ciclo",
                    horas);
            return;
        }
        LocalDateTime limite = LocalDateTime.now(Constants.ZONA_MERIDA).minusHours(horas);
        List<Pedido> abandonados = pedidoRepository.findMercadoPagoAbandonados(limite);
        if (abandonados.isEmpty()) return;

        for (Pedido pedido : abandonados) {
            // Race con el webhook de aprobación: entre la query y este punto
            // el pago pudo haberse acreditado y el pedido ya no es abandonado.
            // Re-leemos el estado fresco desde BD y descartamos si cambió.
            Pedido actual = pedidoRepository.findById(pedido.getIdPedido()).orElse(null);
            if (actual == null) continue;
            if (actual.isPagado() || actual.getConfirmadoCocinaEn() != null) {
                log.info(
                        "MP abandonado descartado (estado cambió entre query y delete): idPedido={} pagado={} confirmadoCocinaEn={}",
                        actual.getIdPedido(), actual.isPagado(), actual.getConfirmadoCocinaEn());
                continue;
            }
            // TODO HU35 — cuando exista soft-delete a nivel de dominio
            // (campos cancelado_en/cancelado_por), reemplazar este delete
            // por pedido.setCanceladoEn(now()) + save para preservar el
            // registro con auditoría.
            pedidoRepository.delete(actual);
            log.info(
                    "MP abandonado eliminado: idPedido={} uuidCliente={} precioFinalOrden={} fechaExpedicionPedido={}",
                    actual.getIdPedido(),
                    actual.getUuidCliente(),
                    actual.getPrecioFinalOrden(),
                    actual.getFechaExpedicionPedido());
        }
    }
}
