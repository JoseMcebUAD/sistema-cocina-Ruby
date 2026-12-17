package com.cocinarubi.domain.service.web;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Cierra en lotes la ventana de prórroga de los pedidos WEB creados hace más
 * de {@link PedidoWebService#VENTANA_CONFIRMACION_MINUTOS} minutos.
 * Capa: Service — orquestación temporal; la lógica de negocio queda en
 * {@link PedidoWebService#confirmarACocina(List)}.
 *
 * <p>Usa {@code fixedDelay} y no {@code fixedRate}: si un ciclo tarda más de
 * lo habitual (consulta pesada, broadcast lento), el siguiente arranca pasados
 * los 30 s después de que el anterior termine, evitando que se solapen y
 * disparen eventos duplicados.</p>
 */
@Component
public class VentanaConfirmacionScheduler {

    private static final long INTERVALO_MS = 30_000L;

    private final PedidoRepository pedidoRepository;
    private final PedidoWebService pedidoWebService;

    public VentanaConfirmacionScheduler(PedidoRepository pedidoRepository,
                                        PedidoWebService pedidoWebService) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoWebService = pedidoWebService;
    }

    @Scheduled(fixedDelay = INTERVALO_MS)
    public void confirmarPedidosVencidos() {
        LocalDateTime limite = LocalDateTime.now(Constants.ZONA_MERIDA)
                .minusMinutes(PedidoWebService.VENTANA_CONFIRMACION_MINUTOS);

        // PedidoRepository: pedidos WEB sin sellar que ya cruzaron el límite de 3 min
        List<Pedido> vencidos = pedidoRepository.findVentanaExpirada(
                PedidoCreadoDesde.WEB, limite);
        if (vencidos.isEmpty()) return;

        // PedidoWebService: sella confirmadoCocinaEn, emite 1 WS broadcast y N auto-impresiones
        pedidoWebService.confirmarACocina(vencidos);
    }
}
