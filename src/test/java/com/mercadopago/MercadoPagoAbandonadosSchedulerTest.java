package com.mercadopago;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.config.MercadoPagoProperties;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.service.MercadoPagoAbandonadosScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios del scheduler que elimina pedidos MercadoPago abandonados.
 * Capa: Service — orquestación temporal.
 *
 * <p>Los tests cubren el comportamiento al nivel del scheduler: delegación
 * correcta a la query, cálculo del límite con zona Mérida, propagación de
 * la propiedad {@code abandonoHoras} y logging de cada eliminación. El
 * filtro JPQL en sí ({@code pagado=false AND confirmadoCocinaEn IS NULL}
 * etc.) se verifica por integración manual — el proyecto no tiene
 * {@code @DataJpaTest}.</p>
 */
@ExtendWith(MockitoExtension.class)
class MercadoPagoAbandonadosSchedulerTest {

    @Mock private PedidoRepository pedidoRepository;
    @Mock private MercadoPagoProperties mpProperties;

    private MercadoPagoAbandonadosScheduler scheduler() {
        return new MercadoPagoAbandonadosScheduler(pedidoRepository, mpProperties);
    }

    private Pedido pedidoAbandonado(int id) {
        return Pedido.builder()
                .idPedido(id)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .uuidCliente("uuid-" + id)
                .precioFinalOrden(new BigDecimal("150.00"))
                .fechaExpedicionPedido(LocalDateTime.now(Constants.ZONA_MERIDA).minusHours(10))
                .pagado(false)
                .confirmadoCocinaEn(null)
                .build();
    }

    @Test
    void limpiarAbandonados_sinResultados_noInvocaDelete() {
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of());

        scheduler().limpiarAbandonados();

        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }

    @Test
    void limpiarAbandonados_conResultados_eliminaCadaUno() {
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        Pedido p1 = pedidoAbandonado(101);
        Pedido p2 = pedidoAbandonado(102);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of(p1, p2));
        // Re-lectura justo antes del delete (guard anti race-condition):
        // el scheduler re-fetchea para asegurar que el pedido sigue abandonado.
        when(pedidoRepository.findById(101)).thenReturn(Optional.of(p1));
        when(pedidoRepository.findById(102)).thenReturn(Optional.of(p2));

        scheduler().limpiarAbandonados();

        verify(pedidoRepository).delete(p1);
        verify(pedidoRepository).delete(p2);
    }

    @Test
    void limpiarAbandonados_calculaLimite_desde_abandonoHoras_enZonaMerida() {
        // La propiedad abandonoHoras se resta del NOW en zona Mérida para
        // calcular el límite. Verificamos con una ventana de +-1s.
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of());

        LocalDateTime esperado = LocalDateTime.now(Constants.ZONA_MERIDA).minusHours(5);
        scheduler().limpiarAbandonados();

        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(pedidoRepository).findMercadoPagoAbandonados(cap.capture());
        long deltaSeg = Math.abs(ChronoUnit.SECONDS.between(cap.getValue(), esperado));
        assertTrue(deltaSeg <= 1,
                "El límite debe estar dentro de ±1s de NOW(ZONA_MERIDA) - 5h (delta=" + deltaSeg + "s)");
    }

    @Test
    void limpiarAbandonados_respetaValorPersonalizadoDeAbandonoHoras() {
        // Si la configuración override `mercadopago.abandono-horas=2`, el
        // límite debe ser NOW - 2h. Garantiza que no haya un 5 hard-codeado.
        when(mpProperties.getAbandonoHoras()).thenReturn(2);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of());

        LocalDateTime esperado = LocalDateTime.now(Constants.ZONA_MERIDA).minusHours(2);
        scheduler().limpiarAbandonados();

        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(pedidoRepository).findMercadoPagoAbandonados(cap.capture());
        long deltaSeg = Math.abs(ChronoUnit.SECONDS.between(cap.getValue(), esperado));
        assertTrue(deltaSeg <= 1,
                "Debe usar el valor configurado (2h), no un default hardcodeado");
    }

    @Test
    void limpiarAbandonados_llamaDelete_exactamenteUnaVezPorPedido() {
        // Protección contra bugs de re-entrancia: aunque el scheduler corra
        // por accidente dentro de la misma transacción, cada pedido se elimina
        // una sola vez (la query devuelve la lista y el bucle itera una vez).
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        Pedido p = pedidoAbandonado(999);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of(p));
        when(pedidoRepository.findById(999)).thenReturn(Optional.of(p));

        scheduler().limpiarAbandonados();

        verify(pedidoRepository).delete(p);
        assertEquals(999, p.getIdPedido(), "Guard trivial para que el captor no se marque unused");
    }

    @Test
    void limpiarAbandonados_racePedidoPagadoEntreQueryYDelete_noBorra() {
        // Edge crítico detectado por edge-case-tester: la query devolvió el
        // pedido con pagado=false, pero entre esa query y el delete el webhook
        // approved lo marcó como pagado. El scheduler debe re-leer y abortar.
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        Pedido snapshot = pedidoAbandonado(401);
        // La query entregó este snapshot:
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of(snapshot));
        // Pero al re-leer, ya está pagado (webhook ganó la race):
        Pedido actual = Pedido.builder()
                .idPedido(401)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .fechaExpedicionPedido(snapshot.getFechaExpedicionPedido())
                .pagado(true) // ← cambió
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(401)).thenReturn(Optional.of(actual));

        scheduler().limpiarAbandonados();

        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }

    @Test
    void limpiarAbandonados_raceConfirmadoCocinaEntreQueryYDelete_noBorra() {
        // Variante del edge anterior: entre query y delete el pedido se selló
        // a cocina (sería raro para MP pero defensivo).
        when(mpProperties.getAbandonoHoras()).thenReturn(5);
        Pedido snapshot = pedidoAbandonado(402);
        when(pedidoRepository.findMercadoPagoAbandonados(any(LocalDateTime.class)))
                .thenReturn(List.of(snapshot));
        Pedido actual = Pedido.builder()
                .idPedido(402)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .fechaExpedicionPedido(snapshot.getFechaExpedicionPedido())
                .pagado(false)
                .confirmadoCocinaEn(LocalDateTime.now()) // ← cambió
                .build();
        when(pedidoRepository.findById(402)).thenReturn(Optional.of(actual));

        scheduler().limpiarAbandonados();

        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }

    @Test
    void limpiarAbandonados_abandonoHorasCero_abortaSinQuery() {
        // Configuración inválida: `abandono-horas=0` convertiría el límite en
        // NOW y borraría pedidos MP recién creados. El scheduler debe abortar
        // sin ni siquiera consultar la query.
        when(mpProperties.getAbandonoHoras()).thenReturn(0);

        scheduler().limpiarAbandonados();

        verify(pedidoRepository, never())
                .findMercadoPagoAbandonados(any(LocalDateTime.class));
        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }

    @Test
    void limpiarAbandonados_abandonoHorasNegativo_abortaSinQuery() {
        when(mpProperties.getAbandonoHoras()).thenReturn(-1);

        scheduler().limpiarAbandonados();

        verify(pedidoRepository, never())
                .findMercadoPagoAbandonados(any(LocalDateTime.class));
        verify(pedidoRepository, never()).delete(any(Pedido.class));
    }
}
