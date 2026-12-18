package com.pedidoweb;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.CodigoClienteRepository;
import com.cocinarubi.dao.HorarioAtencionRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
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
 * inmutabilidad de {@code metodoPagoPrincipal} y {@code metodoPagoSecundario}
 * en {@code update()} desde el canal WEB.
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
    @Mock private MercadoPagoTransaccionRepository transaccionRepository;

    private PedidoWebService pedidoWebService;

    private static final String UUID_CLIENTE = "uuid-cliente-test";
    private static final int ID_PEDIDO = 42;

    // Mensaje emitido por verificarHorarioModalidad cuando el repo no encuentra
    // horario para el día — lo usamos como marcador positivo del paso al que
    // debería llegar el flujo cuando el guard de metodoPago NO dispara.
    private static final String MSG_HORARIO_NO_HAY_SERVICIO = "No hay servicio de";
    private static final String MSG_GUARD_METODO_PAGO = "El método de pago no se puede modificar";

    @BeforeEach
    void setUp() {
        // OfertaMapper se inyecta al PedidoMapper (dependencia indirecta), no al service directamente.
        PedidoMapper pedidoMapper = spy(new PedidoMapper(comboService, clienteRepository, ofertaMapper, transaccionRepository));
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

    private PedidoRequestDTO crearDtoWebPickUp(MetodoPago principal, MetodoPago secundario) {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(principal);
        dto.setMetodoPagoSecundario(secundario);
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

    private Pedido pedidoEnBD(MetodoPago principal, MetodoPago secundario, LocalDateTime confirmadoCocinaEn) {
        return Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(principal)
                .metodoPagoSecundario(secundario)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .confirmadoCocinaEn(confirmadoCocinaEn)
                .build();
    }

    // ── Tests del guard de inmutabilidad ──────────────────────────────────────

    @Test
    @DisplayName("update - mismo metodoPago (principal y secundario) deja pasar el guard y alcanza verificarHorarioModalidad")
    public void update_mismoMetodoPago_alcanzaValidacionDeHorario() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.EFECTIVO, null, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dto.setComentario("cambio de contenido permitido en la ventana");

        // Sin stub de horarioRepo, verificarHorarioModalidad falla con "No hay servicio de ...".
        // Ese mensaje es la señal positiva de que el guard de metodoPago NO disparó y el flujo
        // avanzó hasta el siguiente validador esperado.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertTrue(ex.getMessage().contains(MSG_HORARIO_NO_HAY_SERVICIO),
                "El flujo debería haber llegado a verificarHorarioModalidad; mensaje real: " + ex.getMessage());
        assertFalse(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "Con mismo metodoPago el guard no debe disparar; mensaje real: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - metodoPagoPrincipal distinto dentro de ventana lanza 422 del guard")
    public void update_metodoPagoPrincipalDistinto_dentroDeVentana_lanza422() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TARJETA, null, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "Mensaje inesperado: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - metodoPagoPrincipal null en DTO contra valor persistido lanza 422 (puerta trasera cerrada)")
    public void update_metodoPagoPrincipalNullEnDto_lanza422() {
        // Puerta trasera que cerramos: super.update() sobreescribe con el valor del DTO
        // sin discriminar, así que un null en el DTO borraría el metodoPago persistido.
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TARJETA, null, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(null, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "Mensaje inesperado: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - metodoPagoSecundario distinto lanza 422 del guard")
    public void update_metodoPagoSecundarioDistinto_lanza422() {
        // Pedido persistido con doble pago (TARJETA principal + EFECTIVO secundario).
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TARJETA, MetodoPago.EFECTIVO, null)));

        // DTO mantiene el principal pero cambia el secundario a null — el guard debe disparar igual.
        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.TARJETA, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "Mensaje inesperado: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - metodoPago distinto fuera de ventana reporta el guard antes que verificarVentanaEdicion")
    public void update_metodoPagoDistinto_fueraDeVentana_lanza422DeMetodoPago() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.TARJETA, null, LocalDateTime.now().minusMinutes(5))));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        // El guard corre ANTES de verificarVentanaEdicion, por lo que debe salir
        // el mensaje de método de pago y NO el de ventana cerrada.
        assertTrue(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "Debe salir el mensaje del guard; mensaje real: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("ventana"),
                "No debe haberse alcanzado verificarVentanaEdicion; mensaje real: " + ex.getMessage());
    }

}
