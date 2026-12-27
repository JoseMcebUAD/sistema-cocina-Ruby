package com.mapper;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion.TipoEntidad;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.mapper.OfertaMapper;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.ComboService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import com.cocinarubi.domain.entity.OrdenRuta;
import com.cocinarubi.domain.entity.PedidoDomicilio;
import com.cocinarubi.domain.entity.Ruta;
import com.cocinarubi.presentation.dto.response.PedidoDomicilioResponseDTO;

/**
 * Tests unitarios para {@link PedidoMapper} — enfocados en los campos MP
 * {@code estadoPagoMercadoPago} y {@code fechaPagoMercadoPago} de {@link PedidoResponseDTO}.
 * Capa: Mapper — test con Mockito, sin Spring context ni base de datos.
 */
@ExtendWith(MockitoExtension.class)
public class PedidoMapperTest {

    @Mock private ComboService comboService;
    @Mock private ClienteRepository clienteRepository;
    @Mock private OfertaMapper ofertaMapper;
    @Mock private MercadoPagoTransaccionRepository transaccionRepository;
    @Mock private Pedido pedido;

    private PedidoMapper pedidoMapper;

    private static final int ID_PEDIDO = 7;

    @BeforeEach
    void setUp() {
        pedidoMapper = new PedidoMapper(comboService, clienteRepository, ofertaMapper, transaccionRepository);
        // Mínimo para que el mapper no lance NPE; lenient porque no todos los tests
        // ejercen todos los getters directamente.
        lenient().when(pedido.getIdPedido()).thenReturn(ID_PEDIDO);
        lenient().when(pedido.getComidasPedido()).thenReturn(List.of());
        lenient().when(pedido.getDesayunosPedido()).thenReturn(List.of());
        lenient().when(pedido.getBasicosPedido()).thenReturn(List.of());
        lenient().when(pedido.getProductosCocina()).thenReturn(List.of());
        lenient().when(pedido.getCombosPedido()).thenReturn(List.of());
        lenient().when(pedido.getTarifasEspeciales()).thenReturn(List.of());
        lenient().when(pedido.getOfertasPedido()).thenReturn(List.of());
        lenient().when(pedido.getPedidoDomicilio()).thenReturn(null);
        lenient().when(pedido.getPedidoDomicilioCocina()).thenReturn(null);
        lenient().when(pedido.getPedidoCocina()).thenReturn(null);
        lenient().when(pedido.getPagoClientePrincipal()).thenReturn(null);
        lenient().when(pedido.getUuidCliente()).thenReturn(null);
    }

    @Test
    @DisplayName("toResponseDTO - pedido MP con transacción aprobada expone estado y fecha")
    public void toResponseDTO_conTransaccionMPAprobada_exponeFecha() {
        LocalDateTime fechaAprobacion = LocalDateTime.of(2025, 6, 10, 14, 30);
        MercadoPagoTransaccion txn = MercadoPagoTransaccion.builder()
                .status("approved")
                .fechaAprobacion(fechaAprobacion)
                .build();
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.MERCADO_PAGO);
        when(transaccionRepository.findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
                TipoEntidad.PEDIDO, (long) ID_PEDIDO))
                .thenReturn(Optional.of(txn));

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertEquals("approved", dto.getEstadoPagoMercadoPago());
        assertEquals(fechaAprobacion, dto.getFechaPagoMercadoPago());
    }

    @Test
    @DisplayName("toResponseDTO - pedido MP sin transacción registrada deja ambos campos null")
    public void toResponseDTO_sinTransaccion_camposNulos() {
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.MERCADO_PAGO);
        when(transaccionRepository.findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
                TipoEntidad.PEDIDO, (long) ID_PEDIDO))
                .thenReturn(Optional.empty());

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertNull(dto.getEstadoPagoMercadoPago());
        assertNull(dto.getFechaPagoMercadoPago());
    }

    @Test
    @DisplayName("toResponseDTO - pedido MP con transacción aprobada propaga montoNetoMp al DTO")
    public void toResponseDTO_conTransaccionMPAprobada_exponeMontoNeto() {
        BigDecimal neto = new BigDecimal("145.60");
        MercadoPagoTransaccion txn = MercadoPagoTransaccion.builder()
                .status("approved")
                .fechaAprobacion(LocalDateTime.of(2025, 6, 10, 14, 30))
                .montoNeto(neto)
                .build();
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.MERCADO_PAGO);
        when(transaccionRepository.findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
                TipoEntidad.PEDIDO, (long) ID_PEDIDO))
                .thenReturn(Optional.of(txn));

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertEquals(neto, dto.getMontoNetoMp());
    }

    @Test
    @DisplayName("toResponseDTO - pedido no-MP deja montoNetoMp null sin consultar la tabla MP")
    public void toResponseDTO_pedidoNoMP_montoNetoMpNulo() {
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.EFECTIVO);

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertNull(dto.getMontoNetoMp());
    }

    @Test
    @DisplayName("HU33 - toResponseDTO propaga fechaInicioVentana al DTO")
    public void toResponseDTO_propagaFechaInicioVentana() {
        LocalDateTime inicio = LocalDateTime.of(2026, 12, 21, 10, 45);
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.EFECTIVO);
        when(pedido.getFechaInicioVentana()).thenReturn(inicio);

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertEquals(inicio, dto.getFechaInicioVentana());
    }

    @Test
    @DisplayName("HU33 - toResponseDTO propaga fechaInicioVentana null para MP sin pagar")
    public void toResponseDTO_fechaInicioVentanaNull_paraMPSinPagar() {
        when(pedido.getMetodoPagoPrincipal()).thenReturn(MetodoPago.MERCADO_PAGO);
        when(pedido.getFechaInicioVentana()).thenReturn(null);
        when(transaccionRepository.findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
                TipoEntidad.PEDIDO, (long) ID_PEDIDO))
                .thenReturn(Optional.empty());

        PedidoResponseDTO dto = pedidoMapper.toResponseDTO(pedido);

        assertNull(dto.getFechaInicioVentana());
    }

    // ── toDomicilioDTO: tiempo estimado de reparto (CARD-94) ─────────────────

    /** Arma un PedidoDomicilio con la ruta y el grupo de reparto indicados. */
    private PedidoDomicilio domicilioCon(Ruta ruta) {
        return PedidoDomicilio.builder()
                .idPedido(ID_PEDIDO)
                .ruta(ruta)
                .direccion("Calle 1")
                .codigo("ABC")
                .tarifa(java.math.BigDecimal.TEN)
                .build();
    }

    @Test
    @DisplayName("toDomicilioDTO - copia el tiempo estimado del grupo de reparto de la ruta")
    public void toDomicilioDTO_exponeTiempoEstimadoMin() {
        // El pedido tiene que llevar el tiempo que se le prometio al cliente, no solo
        // /web/rutas: si manana le cambian el horario a la zona, la confirmacion y el
        // historial deben seguir mostrando lo que se dijo al comprar.
        Ruta ruta = Ruta.builder()
                .idRuta(3).nombre("Norte")
                .ordenRuta(OrdenRuta.builder().idOrdenRuta(2).tiempoEstimadoMin(40).build())
                .build();

        PedidoDomicilioResponseDTO dto = pedidoMapper.toDomicilioDTO(domicilioCon(ruta));

        assertEquals(40, dto.getTiempoEstimadoMin());
    }

    @Test
    @DisplayName("toDomicilioDTO - ruta sin grupo de reparto deja el tiempo en null")
    public void toDomicilioDTO_rutaSinOrdenRuta_tiempoNull() {
        Ruta ruta = Ruta.builder().idRuta(4).nombre("Sur").ordenRuta(null).build();

        PedidoDomicilioResponseDTO dto = pedidoMapper.toDomicilioDTO(domicilioCon(ruta));

        assertNull(dto.getTiempoEstimadoMin());
        assertEquals(4, dto.getIdRuta());
    }

    @Test
    @DisplayName("toDomicilioDTO - ruta borrada del catalogo no rompe el mapeo")
    public void toDomicilioDTO_sinRuta_tiempoNull() {
        // La ruta puede haberse eliminado despues de crear el pedido: el mapper ya lo
        // contemplaba para id y nombre, el tiempo tiene que seguir la misma regla.
        PedidoDomicilioResponseDTO dto = pedidoMapper.toDomicilioDTO(domicilioCon(null));

        assertNull(dto.getTiempoEstimadoMin());
        assertNull(dto.getNombreRuta());
    }
}
