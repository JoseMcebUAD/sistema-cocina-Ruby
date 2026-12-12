package com.estadisticas;

import com.cocinarubi.Constants;
import com.cocinarubi.dao.EstadisticasRepository;
import com.cocinarubi.dao.PagoRepartidorRepository;
import com.cocinarubi.dao.PedidoDomicilioRepository;
import com.cocinarubi.dao.VistaResumenPedidoRepository;
import com.cocinarubi.dao.estadisticas.CatalogoEstadisticasRepository;
import com.cocinarubi.domain.service.EstadisticasService;
import com.cocinarubi.presentation.dto.response.EstadisticaRutaItemDTO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios de {@link EstadisticasService#getIngresosPorRuta}.
 * Capa: unit test con Mockito; no toca base de datos.
 */
@ExtendWith(MockitoExtension.class)
class EstadisticasRutaServiceTest {

    @Mock private VistaResumenPedidoRepository vistaResumenPedidoRepository;
    @Mock private EstadisticasRepository estadisticasRepository;
    @Mock private CatalogoEstadisticasRepository catalogoEstadisticasRepository;
    @Mock private PagoRepartidorRepository pagoRepartidorRepository;
    @Mock private PedidoDomicilioRepository pedidoDomicilioRepository;

    private EstadisticasService service;

    @BeforeEach
    void setUp() {
        service = new EstadisticasService(
                vistaResumenPedidoRepository,
                estadisticasRepository,
                catalogoEstadisticasRepository,
                pagoRepartidorRepository,
                pedidoDomicilioRepository);
    }

    @Test
    @DisplayName("Con filtro de fechas: DTO trae idRuta, nombre, idOrdenRuta, tarifaEnvio, ingresos y numeroPedidos")
    void conFiltroFechas_devuelveCamposEnriquecidos() {
        LocalDateTime desde = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime hasta = LocalDateTime.of(2026, 12, 1, 23, 59, 59);

        EstadisticaRutaItemDTO itemWeb = new EstadisticaRutaItemDTO(
                10, "Ruta Centro", 1, bd("25.00"), bd("500.00"));

        when(estadisticasRepository.findIngresosPorRutaWeb(desde, hasta, null))
                .thenReturn(List.of(itemWeb));
        when(estadisticasRepository.findIngresosPorRutaCocina(desde, hasta, null))
                .thenReturn(List.of());
        when(estadisticasRepository.findConteosPedidosPorRutaWeb(desde, hasta))
                .thenReturn(List.<Object[]>of(fila(10, 7L)));
        when(estadisticasRepository.findConteosPedidosPorRutaCocina(desde, hasta))
                .thenReturn(List.of());

        List<EstadisticaRutaItemDTO> resultado = service.getIngresosPorRuta(desde, hasta, null);

        assertEquals(1, resultado.size());
        EstadisticaRutaItemDTO dto = resultado.get(0);
        assertEquals(10, dto.getIdRuta());
        assertEquals("Ruta Centro", dto.getNombre());
        assertEquals(1, dto.getIdOrdenRuta());
        assertEquals(0, bd("25.00").compareTo(dto.getTarifaEnvio()));
        assertEquals(0, bd("500.00").compareTo(dto.getIngresos()));
        assertEquals(7L, dto.getNumeroPedidos());
    }

    @Test
    @DisplayName("Sin filtro de fechas: el conteo usa el rango HOY en ZONA_MERIDA; los ingresos no lo aplican")
    void sinFiltroFechas_conteoUsaRangoHoy() {
        EstadisticaRutaItemDTO itemCocina = new EstadisticaRutaItemDTO(
                20, "Ruta Norte", 2, bd("30.00"), bd("1000.00"));

        when(estadisticasRepository.findIngresosPorRutaWeb(null, null, null))
                .thenReturn(List.of());
        when(estadisticasRepository.findIngresosPorRutaCocina(null, null, null))
                .thenReturn(List.of(itemCocina));
        when(estadisticasRepository.findConteosPedidosPorRutaWeb(any(), any()))
                .thenReturn(List.of());
        when(estadisticasRepository.findConteosPedidosPorRutaCocina(any(), any()))
                .thenReturn(List.<Object[]>of(fila(20, 3L)));

        List<EstadisticaRutaItemDTO> resultado = service.getIngresosPorRuta(null, null, null);

        ArgumentCaptor<LocalDateTime> desdeCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> hastaCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        org.mockito.Mockito.verify(estadisticasRepository)
                .findConteosPedidosPorRutaCocina(desdeCaptor.capture(), hastaCaptor.capture());

        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        assertEquals(hoy.atStartOfDay(), desdeCaptor.getValue());
        assertEquals(hoy.atTime(23, 59, 59), hastaCaptor.getValue());

        assertEquals(1, resultado.size());
        assertEquals(3L, resultado.get(0).getNumeroPedidos());
    }

    @Test
    @DisplayName("Ruta solo en flujo COCINA: aparece en el resultado con su conteo")
    void rutaSoloCocina_apareceConConteo() {
        LocalDateTime desde = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime hasta = LocalDateTime.of(2026, 12, 1, 23, 59, 59);

        EstadisticaRutaItemDTO itemCocina = new EstadisticaRutaItemDTO(
                30, "Ruta Sur", 3, bd("20.00"), bd("200.00"));

        when(estadisticasRepository.findIngresosPorRutaWeb(desde, hasta, null))
                .thenReturn(List.of());
        when(estadisticasRepository.findIngresosPorRutaCocina(desde, hasta, null))
                .thenReturn(List.of(itemCocina));
        when(estadisticasRepository.findConteosPedidosPorRutaWeb(desde, hasta))
                .thenReturn(List.of());
        when(estadisticasRepository.findConteosPedidosPorRutaCocina(desde, hasta))
                .thenReturn(List.<Object[]>of(fila(30, 5L)));

        List<EstadisticaRutaItemDTO> resultado = service.getIngresosPorRuta(desde, hasta, null);

        assertEquals(1, resultado.size());
        assertEquals(30, resultado.get(0).getIdRuta());
        assertEquals(5L, resultado.get(0).getNumeroPedidos());
    }

    @Test
    @DisplayName("Ruta presente en WEB y COCINA: numeroPedidos suma los conteos de ambas fuentes")
    void rutaEnAmbosFlujos_sumaConteos() {
        LocalDateTime desde = LocalDateTime.of(2026, 12, 1, 0, 0);
        LocalDateTime hasta = LocalDateTime.of(2026, 12, 1, 23, 59, 59);

        EstadisticaRutaItemDTO itemWeb = new EstadisticaRutaItemDTO(
                40, "Ruta Este", 4, bd("15.00"), bd("300.00"));
        EstadisticaRutaItemDTO itemCocina = new EstadisticaRutaItemDTO(
                40, "Ruta Este", 4, bd("15.00"), bd("400.00"));

        when(estadisticasRepository.findIngresosPorRutaWeb(desde, hasta, null))
                .thenReturn(List.of(itemWeb));
        when(estadisticasRepository.findIngresosPorRutaCocina(desde, hasta, null))
                .thenReturn(List.of(itemCocina));
        when(estadisticasRepository.findConteosPedidosPorRutaWeb(desde, hasta))
                .thenReturn(List.<Object[]>of(fila(40, 2L)));
        when(estadisticasRepository.findConteosPedidosPorRutaCocina(desde, hasta))
                .thenReturn(List.<Object[]>of(fila(40, 6L)));

        List<EstadisticaRutaItemDTO> resultado = service.getIngresosPorRuta(desde, hasta, null);

        assertEquals(1, resultado.size());
        EstadisticaRutaItemDTO dto = resultado.get(0);
        assertEquals(40, dto.getIdRuta());
        // Ingresos fusionados por fusionarPorRuta: 300 + 400 = 700
        assertEquals(0, bd("700.00").compareTo(dto.getIngresos()));
        // Conteos sumados: 2 (web) + 6 (cocina) = 8
        assertEquals(8L, dto.getNumeroPedidos());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    /** Fila simulada de query JPQL `SELECT r.idRuta, COUNT(p)`. */
    private static Object[] fila(Integer idRuta, Long conteo) {
        return new Object[]{idRuta, conteo};
    }
}
