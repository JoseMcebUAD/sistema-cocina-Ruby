package com.pedidoweb;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.CodigoClienteRepository;
import com.cocinarubi.dao.HorarioAtencionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.TarifaEspecialRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.mapper.OfertaMapper;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.CatalogoPedidoService;
import com.cocinarubi.domain.service.ComboService;
import com.cocinarubi.domain.service.PedidoOfertaService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.PedidoWebService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoConfirmationImp;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoValidationImp;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios para {@link PedidoWebService} — enfocados en el guard de
 * inmutabilidad de {@code metodoPagoPrincipal} en {@code update()} desde el canal WEB.
 * Capa: Service — test con Mockito, sin Spring context ni base de datos.
 */
@ExtendWith(MockitoExtension.class)
public class PedidoWebServiceTest {

    @Mock private PedidoRepository pedidoRepository;
    @Mock private PedidoValidationImp pedidoValidation;
    @Mock private PedidoConfirmationImp pedidoConfirmation;
    @Mock private CatalogoPedidoService catalogoPedido;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private TarifaEspecialRepository tarifaEspecialRepository;
    @Mock private PedidoOfertaService pedidoOferta;
    @Mock private ClienteRepository clienteRepository;
    @Mock private HorarioAtencionRepository horarioRepo;
    @Mock private RutaService rutaService;
    @Mock private HttpServletRequest httpRequest;
    @Mock private CodigoClienteRepository codigoClienteRepository;
    @Mock private ComboService comboService;
    @Mock private OfertaMapper ofertaMapper;

    private PedidoWebService pedidoWebService;

    private static final String UUID_CLIENTE = "uuid-cliente-test";
    private static final int ID_PEDIDO = 42;

    @BeforeEach
    void setUp() {
        PedidoMapper pedidoMapper = spy(new PedidoMapper(comboService, clienteRepository, ofertaMapper));
        pedidoWebService = new PedidoWebService(
                pedidoRepository, pedidoValidation, pedidoConfirmation, pedidoMapper,
                catalogoPedido, eventPublisher, tarifaEspecialRepository, pedidoOferta,
                clienteRepository, horarioRepo, rutaService, httpRequest, codigoClienteRepository);

        // Autenticación WEB: el filtro ya dejó el Cliente en el request attribute
        Cliente clienteAutenticado = Cliente.builder()
                .uuidCliente(UUID_CLIENTE)
                .tokenExpiracion(LocalDateTime.now().plusHours(1))
                .nombre("Cliente Test")
                .build();
        lenient().when(httpRequest.getAttribute(ClienteSessionFilter.CLIENTE_ATTR))
                .thenReturn(clienteAutenticado);
    }

    private PedidoRequestDTO crearDtoWebPickUp(MetodoPago metodoPago) {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(metodoPago);
        dto.setTipoPedido(TipoPedido.PICK_UP);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.WEB);
        dto.setUuidCliente(UUID_CLIENTE);
        dto.setNombreCliente("Cliente Test");
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    private Pedido pedidoEnBD(MetodoPago metodoPago, LocalDateTime confirmadoCocinaEn) {
        return Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(metodoPago)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .confirmadoCocinaEn(confirmadoCocinaEn)
                .build();
    }

    // ── Tests del guard de inmutabilidad de metodoPago ────────────────────────

    @Test
    @DisplayName("update - mismo metodoPago (TRANSFERENCIA = TRANSFERENCIA) no dispara el guard")
    public void update_mismoMetodoPago_guardNoDispara() {
        // Pedido existente con TRANSFERENCIA en ventana de prórroga abierta
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TRANSFERENCIA, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.TRANSFERENCIA);
        dto.setComentario("cambio de contenido permitido en la ventana");

        // horarioRepo sin stub → verificarHorarioModalidad tira otra BusinessException,
        // pero la señal que nos importa es que el guard de metodoPago NO haya disparado.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertFalse(ex.getMessage().contains("El método de pago no se puede modificar"),
                "Con el mismo metodoPago el guard no debe disparar; mensaje real: " + ex.getMessage());
        System.out.println("[OK] update con mismo metodoPago no disparó guard de inmutabilidad");
    }

    @Test
    @DisplayName("update - metodoPago distinto dentro de la ventana lanza 422 del guard")
    public void update_metodoPagoDistinto_dentroDeVentana_lanza422() {
        // Pedido TRANSFERENCIA, confirmadoCocinaEn = null → ventana abierta
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TRANSFERENCIA, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains("El método de pago no se puede modificar"),
                "Mensaje inesperado: " + ex.getMessage());
        System.out.println("[OK] update con metodoPago distinto dentro de ventana lanzó 422 del guard");
    }

    @Test
    @DisplayName("update - metodoPago null en DTO omite el guard (early-return)")
    public void update_metodoPagoNullEnDto_guardNoDispara() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TRANSFERENCIA, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(null);

        // Igual que en el test "mismo metodoPago": el guard no debe disparar aunque la cadena
        // falle después por horario u otra validación.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertFalse(ex.getMessage().contains("El método de pago no se puede modificar"),
                "Con metodoPago null el guard debe hacer early-return; mensaje real: " + ex.getMessage());
        System.out.println("[OK] update con metodoPago null en DTO omitió el guard");
    }

    @Test
    @DisplayName("update - metodoPago distinto fuera de ventana lanza 422 del guard (no de ventana cerrada)")
    public void update_metodoPagoDistinto_fueraDeVentana_lanza422DeMetodoPago() {
        // Pedido TRANSFERENCIA con confirmadoCocinaEn != null → ventana cerrada
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TRANSFERENCIA, LocalDateTime.now().minusMinutes(5))));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        // El guard corre ANTES de verificarVentanaEdicion, por lo que debe salir
        // el mensaje de metodo de pago y NO el de ventana cerrada.
        assertTrue(ex.getMessage().contains("El método de pago no se puede modificar"),
                "Debe salir el mensaje del guard; mensaje real: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("ventana"),
                "No debe haberse alcanzado verificarVentanaEdicion; mensaje real: " + ex.getMessage());
        System.out.println("[OK] update fuera de ventana con metodoPago distinto reporta el guard antes que la ventana");
    }

}
