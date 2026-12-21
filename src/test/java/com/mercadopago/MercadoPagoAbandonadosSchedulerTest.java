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

        scheduler().limpiarAbandonados();

        verify(pedidoRepository).delete(p);
        assertEquals(999, p.getIdPedido(), "Guard trivial para que el captor no se marque unused");
    }
}
