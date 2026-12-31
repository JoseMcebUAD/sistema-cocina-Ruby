package com.pedidoweb;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.service.web.PedidoWebService;
import com.cocinarubi.domain.service.web.VentanaConfirmacionScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios del scheduler que cierra la ventana de edición de pedidos WEB.
 * Capa: Service — orquestación temporal.
 *
 * <p>HU33 verifica que la lógica de "qué contar como vencido" ahora depende de
 * {@code fechaInicioVentana}. Como el filtro SQL vive en la query JPQL
 * ({@link PedidoRepository#findVentanaExpirada}), la cobertura completa
 * requeriría un test de integración con MySQL. Aquí se cubre el comportamiento
 * del scheduler: calcula correctamente el límite temporal con la zona Mérida y
 * delega el sellado al service solo si hay resultados.
 */
@ExtendWith(MockitoExtension.class)
class VentanaConfirmacionSchedulerTest {

    @Mock private PedidoRepository pedidoRepository;
    @Mock private PedidoWebService pedidoWebService;

    private VentanaConfirmacionScheduler scheduler() {
        return new VentanaConfirmacionScheduler(pedidoRepository, pedidoWebService);
    }

    @Test
    void confirmarPedidosVencidos_sinResultados_noInvocaConfirmarACocina() {
        when(pedidoRepository.findVentanaExpirada(eq(PedidoCreadoDesde.WEB), any(LocalDateTime.class)))
                .thenReturn(List.of());

        scheduler().confirmarPedidosVencidos();

        verify(pedidoWebService, never()).confirmarACocina(any());
    }

    @Test
    void confirmarPedidosVencidos_pasaLimiteEn3MinutosAnteriores_zonaMerida() {
        // HU33 — el scheduler calcula limite = NOW(ZONA_MERIDA) - VENTANA_CONFIRMACION_MINUTOS.
        // Capturamos el argumento y verificamos que cae en una ventana estrecha
        // alrededor de ese valor.
        when(pedidoRepository.findVentanaExpirada(eq(PedidoCreadoDesde.WEB), any(LocalDateTime.class)))
                .thenReturn(List.of());

        LocalDateTime antes = LocalDateTime.now(Constants.ZONA_MERIDA)
                .minusMinutes(PedidoWebService.VENTANA_CONFIRMACION_MINUTOS)
                .minusSeconds(1);

        scheduler().confirmarPedidosVencidos();

        LocalDateTime despues = LocalDateTime.now(Constants.ZONA_MERIDA)
                .minusMinutes(PedidoWebService.VENTANA_CONFIRMACION_MINUTOS)
                .plusSeconds(1);

        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(pedidoRepository).findVentanaExpirada(eq(PedidoCreadoDesde.WEB), cap.capture());
        LocalDateTime limite = cap.getValue();
        assertTrue(!limite.isBefore(antes) && !limite.isAfter(despues),
                "Limite debe estar en el intervalo [NOW-3min-1s, NOW-3min+1s] en zona Mérida");
    }

    @Test
    void confirmarPedidosVencidos_conResultados_delegaEnPedidoWebService() {
        Pedido vencido1 = new Pedido();
        vencido1.setIdPedido(100);
        // fechaInicioVentana ya vencida; el scheduler no la valida, solo propaga
        // la lista que le entrega la query (que es quien aplica el filtro JPQL).
        vencido1.setFechaInicioVentana(LocalDateTime.now(Constants.ZONA_MERIDA).minusMinutes(5));
        Pedido vencido2 = new Pedido();
        vencido2.setIdPedido(101);
        vencido2.setFechaInicioVentana(LocalDateTime.now(Constants.ZONA_MERIDA).minusMinutes(4));

        when(pedidoRepository.findVentanaExpirada(eq(PedidoCreadoDesde.WEB), any(LocalDateTime.class)))
                .thenReturn(List.of(vencido1, vencido2));

        scheduler().confirmarPedidosVencidos();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Pedido>> cap = ArgumentCaptor.forClass(List.class);
        verify(pedidoWebService).confirmarACocina(cap.capture());
        assertEquals(2, cap.getValue().size(),
                "El scheduler debe pasar al service exactamente lo que devolvió la query");
    }

    @Test
    void confirmarPedidosVencidos_filtroDeCanal_siempreWEB() {
        // HU33 — solo pedidos del canal WEB entran a la ventana de edición;
        // los pedidos COCINA no pasan por el scheduler.
        when(pedidoRepository.findVentanaExpirada(any(PedidoCreadoDesde.class), any(LocalDateTime.class)))
                .thenReturn(List.of());

        scheduler().confirmarPedidosVencidos();

        ArgumentCaptor<PedidoCreadoDesde> cap = ArgumentCaptor.forClass(PedidoCreadoDesde.class);
        verify(pedidoRepository).findVentanaExpirada(cap.capture(), any(LocalDateTime.class));
        assertEquals(PedidoCreadoDesde.WEB, cap.getValue());
    }

    @Test
    void confirmarPedidosVencidos_limiteConsistenteConConstanteDelService() {
        // El scheduler debe usar VENTANA_CONFIRMACION_MINUTOS del service — no
        // duplicar la constante. Usamos un intervalo [esperado-1s, esperado+1s]
        // en vez de ChronoUnit.MINUTES.between porque este ultimo trunca y
        // puede dar 2 o 3 en el cruce de un segundo exacto.
        when(pedidoRepository.findVentanaExpirada(eq(PedidoCreadoDesde.WEB), any(LocalDateTime.class)))
                .thenReturn(List.of());

        LocalDateTime esperado = LocalDateTime.now(Constants.ZONA_MERIDA)
                .minusMinutes(PedidoWebService.VENTANA_CONFIRMACION_MINUTOS);
        scheduler().confirmarPedidosVencidos();

        ArgumentCaptor<LocalDateTime> cap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(pedidoRepository).findVentanaExpirada(eq(PedidoCreadoDesde.WEB), cap.capture());
        LocalDateTime limite = cap.getValue();
        long deltaSegundos = Math.abs(ChronoUnit.SECONDS.between(limite, esperado));
        assertTrue(deltaSegundos <= 1,
                "El scheduler debe restar exactamente VENTANA_CONFIRMACION_MINUTOS del NOW (delta="
                        + deltaSegundos + "s)");
    }

    @Test
    void confirmarPedidosVencidos_pedidoYaConfirmado_noEsReprocesado_HU37() {
        // CA4 — idempotencia de HU37: findVentanaExpirada excluye pedidos con
        // confirmadoCocinaEn IS NOT NULL gracias al filtro JPQL. Este test verifica
        // que el scheduler no delega si la query devuelve vacío (como lo haría para
        // un pedido ya confirmado). La cobertura del filtro JPQL en sí requeriría
        // un test de integración contra MySQL.
        when(pedidoRepository.findVentanaExpirada(eq(PedidoCreadoDesde.WEB), any(LocalDateTime.class)))
                .thenReturn(List.of());

        scheduler().confirmarPedidosVencidos();

        verify(pedidoWebService, never()).confirmarACocina(any());
    }
}
