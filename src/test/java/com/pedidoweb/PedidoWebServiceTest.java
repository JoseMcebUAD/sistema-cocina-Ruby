package com.pedidoweb;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoHorario;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.CodigoClienteRepository;
import com.cocinarubi.dao.HorarioAtencionRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.TarifaEspecialRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.HorarioAtencion;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.mapper.OfertaMapper;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.AltaDemandaService;
import com.cocinarubi.domain.service.CatalogoPedidoService;
import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.domain.service.PedidoOfertaService;
import com.cocinarubi.domain.service.PedidoSuscripcionService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.PedidoWebService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;
import com.cocinarubi.event.ws.PedidoWebActualizadoEvent;
import com.cocinarubi.event.ws.TipoEventoWeb;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.MercadoPagoPreferenceResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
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
    @Mock private PedidoSuscripcionService pedidoSuscripcion;
    @Mock private ClienteRepository clienteRepository;
    @Mock private HorarioAtencionRepository horarioRepo;
    @Mock private RutaService rutaService;
    @Mock private HttpServletRequest httpRequest;
    @Mock private CodigoClienteRepository codigoClienteRepository;
    @Mock private OfertaMapper ofertaMapper;
    @Mock private MercadoPagoTransaccionRepository transaccionRepository;
    @Mock private MercadoPagoService mercadoPagoService;
    @Mock private AltaDemandaService altaDemandaService;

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
        PedidoMapper pedidoMapper = spy(new PedidoMapper(clienteRepository, ofertaMapper, transaccionRepository));
        pedidoWebService = new PedidoWebService(
                pedidoRepository, pedidoValidation, pedidoConfirmation, pedidoMapper,
                catalogoPedido, eventPublisher, tarifaEspecialRepository, pedidoOferta,
                pedidoSuscripcion, clienteRepository, horarioRepo, rutaService, httpRequest, codigoClienteRepository,
                mercadoPagoService, altaDemandaService);

        // Autenticación WEB: el filtro ya dejó el Cliente en el request attribute
        Cliente clienteAutenticado = Cliente.builder()
                .uuidCliente(UUID_CLIENTE)
                .tokenExpiracion(LocalDateTime.now().plusHours(1))
                .nombre("Cliente Test")
                .build();
        lenient().when(httpRequest.getAttribute(ClienteSessionFilter.CLIENTE_ATTR))
                .thenReturn(clienteAutenticado);

        // Sin suscripción es el escenario por defecto de esta clase. Hay que stubear
        // sumarCobertura aunque devuelva cero: el total del pedido se calcula con un
        // subtract sobre su resultado y un mock sin stub devolvería null.
        lenient().when(pedidoSuscripcion.detectar(any())).thenReturn(List.of());
        lenient().when(pedidoSuscripcion.detectar(any(), anyInt())).thenReturn(List.of());
        lenient().when(pedidoSuscripcion.sumarCobertura(any())).thenReturn(BigDecimal.ZERO);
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

    // ── Tests MP: excepción CA5 y regeneración CA7 ───────────────────────────

    @Test
    @DisplayName("update - cambio MP → TRANSFERENCIA con pago pendiente pasa el guard y llega a verificarHorarioModalidad")
    public void update_cambioMPaTransferencia_conPagoPendiente_permitido() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.MERCADO_PAGO, null, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.TRANSFERENCIA, null);

        // Sin stub de horarioRepo, verificarHorarioModalidad lanza "No hay servicio de ...".
        // Ese mensaje confirma que el guard de CA5 dejó pasar el cambio MP→TRANSFERENCIA.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertTrue(ex.getMessage().contains(MSG_HORARIO_NO_HAY_SERVICIO),
                "El flujo debe alcanzar verificarHorarioModalidad; mensaje real: " + ex.getMessage());
        assertFalse(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "El guard no debe haber disparado; mensaje real: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - cambio EFECTIVO → TRANSFERENCIA sigue siendo bloqueado por el guard")
    public void update_cambioEfectivoATransferencia_sigueBloqueado() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoEnBD(MetodoPago.EFECTIVO, null, null)));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.TRANSFERENCIA, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains(MSG_GUARD_METODO_PAGO),
                "El guard debe disparar para EFECTIVO→TRANSFERENCIA; mensaje real: " + ex.getMessage());
    }

    @Test
    @DisplayName("update - pedido MP no pagado regenera preference y popula nuevoInitPointMP en la respuesta")
    public void update_pedidoMPNoPagado_regeneraPreference() {
        Pedido pedidoMP = pedidoEnBD(MetodoPago.MERCADO_PAGO, null, null);
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedidoMP));
        when(pedidoRepository.saveAndFlush(any())).thenReturn(pedidoMP);
        lenient().when(pedidoOferta.detectar(any(), any())).thenReturn(List.of());
        lenient().when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(pedidoOferta.guardar(any(), any())).thenReturn(pedidoMP);
        when(catalogoPedido.calcularTotal(any())).thenReturn(BigDecimal.TEN);
        // HorarioAtencion abierto las 24 h para no depender del reloj del CI
        HorarioAtencion horarioAbierto = HorarioAtencion.builder()
                .atendiendo(true)
                .horaInicioAtencionComidas(LocalTime.of(0, 0))
                .horaCierreAtencionComidas(LocalTime.of(23, 59))
                .build();
        when(horarioRepo.findByTipoHorarioAndDiaSemana(any(TipoHorario.class), anyString()))
                .thenReturn(Optional.of(horarioAbierto));
        // Mapper: sin transacción MP registrada aún
        lenient().when(transaccionRepository
                .findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(any(), any()))
                .thenReturn(Optional.empty());
        MercadoPagoPreferenceResponseDTO prefDto = MercadoPagoPreferenceResponseDTO.builder()
                .preferenceId("PREF-TEST-123")
                .initPoint("https://mp.test/checkout?pref=PREF-TEST-123")
                .sandboxInitPoint("https://sandbox.mp.test/checkout?pref=PREF-TEST-123")
                .build();
        when(mercadoPagoService.crearPreferencePedido(any())).thenReturn(prefDto);

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        PedidoResponseDTO resultado = pedidoWebService.update(ID_PEDIDO, dto);

        assertNotNull(resultado.getNuevoInitPointMP(),
                "nuevoInitPointMP debe estar presente en la respuesta");
        assertEquals(prefDto.getInitPoint(), resultado.getNuevoInitPointMP());
        verify(mercadoPagoService).crearPreferencePedido(any());
    }

    // ── Tests de alta demanda ─────────────────────────────────────────────────

    @Test
    @DisplayName("save - alta demanda activa lanza 503 con errorCode ALTA_DEMANDA")
    public void save_cuandoAltaDemandaActiva_lanza503ConErrorCodeAltaDemanda() {
        when(altaDemandaService.getEstado()).thenReturn(true);

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.save(dto));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getHttpStatus());
        assertEquals(ErrorCode.ALTA_DEMANDA, ex.getTipoErrorCode());
    }

    @Test
    @DisplayName("save - alta demanda inactiva no bloquea por ese motivo (avanza hasta verificarHorarioModalidad)")
    public void save_cuandoAltaDemandaInactiva_noLanzaPorAltaDemanda() {
        when(altaDemandaService.getEstado()).thenReturn(false);

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);

        // Sin stub de horarioRepo, el flujo alcanza verificarHorarioModalidad y lanza
        // "No hay servicio de ...": eso confirma que el guard de alta demanda NO disparó.
        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.save(dto));
        assertTrue(ex.getMessage().contains(MSG_HORARIO_NO_HAY_SERVICIO),
                "Debe alcanzar verificarHorarioModalidad; mensaje real: " + ex.getMessage());
        assertNotEquals(ErrorCode.ALTA_DEMANDA, ex.getTipoErrorCode());
    }

    // ── HU34 — guard solo-comentario tras pago MP ─────────────────────────────

    private static final String MSG_GUARD_SOLO_COMENTARIO =
            "El pedido ya fue pagado. Solo se puede modificar el comentario del pedido.";

    private Pedido pedidoMPPagadoEnBD() {
        return Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .metodoPagoSecundario(null)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .pagado(true)
                .confirmadoCocinaEn(null)
                .precioFinalOrden(new BigDecimal("150.00"))
                .build();
    }

    @Test
    @DisplayName("HU34 - update MP pagado con cambio de tipoPedido lanza 422 solo-comentario")
    public void update_mpPagado_cambioTipoPedido_lanza422() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoMPPagadoEnBD()));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        dto.setTipoPedido(TipoPedido.DOMICILIO); // distinto a PICK_UP persistido

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertEquals(MSG_GUARD_SOLO_COMENTARIO, ex.getMessage());
    }

    @Test
    @DisplayName("HU34 - update MP pagado agregando una linea de comida lanza 422 solo-comentario")
    public void update_mpPagado_agregaLineaComida_lanza422() {
        when(pedidoRepository.findById(ID_PEDIDO))
                .thenReturn(Optional.of(pedidoMPPagadoEnBD()));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        // En vez de comidas vacías mandamos un elemento null (el conteo es 1 vs 0
        // en el persistido), que es la señal que detecta el guard.
        dto.setComidas(java.util.Arrays.asList((com.cocinarubi.presentation.dto.request.ComidaPedidoDTO) null));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertEquals(MSG_GUARD_SOLO_COMENTARIO, ex.getMessage());
    }

    @Test
    @DisplayName("HU34 - update MP pagado solo cambiando comentario responde 200 (short-circuit)")
    public void update_mpPagado_soloComentario_responde200() {
        // El short-circuit salta todas las validaciones de horario/ruta/catalogo
        // y solo persiste el comentario nuevo. Verificamos que no explota y que
        // el repositorio recibe el comentario actualizado.
        Pedido persistido = pedidoMPPagadoEnBD();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(persistido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        dto.setComentario("Sin cilantro por favor");

        PedidoResponseDTO resultado = pedidoWebService.update(ID_PEDIDO, dto);

        assertNotNull(resultado);
        // Validadores de horario/ruta/catalogo NO deben ser alcanzados
        verify(horarioRepo, org.mockito.Mockito.never())
                .findByTipoHorarioAndDiaSemana(any(TipoHorario.class), anyString());
        verify(catalogoPedido, org.mockito.Mockito.never())
                .calcularTotal(any(Pedido.class));
        // El comentario debe haberse aplicado al pedido antes del save
        assertEquals("Sin cilantro por favor", persistido.getComentario());
    }

    @Test
    @DisplayName("HU34 - update MP NO pagado edita libremente (guard no aplica)")
    public void update_mpNoPagado_editaLibremente_alcanzaHorario() {
        Pedido mpSinPagar = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .metodoPagoSecundario(null)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .pagado(false)
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(mpSinPagar));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        dto.setTipoPedido(TipoPedido.DOMICILIO); // cambio permitido porque aun no pago

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        // Sin stub de horarioRepo, llega a verificarHorarioModalidad y falla
        // con "No hay servicio de ..." — no con el guard de solo-comentario.
        assertTrue(ex.getMessage().contains(MSG_HORARIO_NO_HAY_SERVICIO),
                "Debe alcanzar verificarHorarioModalidad; mensaje real: " + ex.getMessage());
        assertNotEquals(MSG_GUARD_SOLO_COMENTARIO, ex.getMessage());
    }

    @Test
    @DisplayName("HU34 - update MP pagado cambiando idRuta del domicilio lanza 422 solo-comentario")
    public void update_mpPagado_cambiaIdRutaDomicilio_lanza422() {
        // Edge crítico: un pedido DOMICILIO MP pagado que intenta cambiar de
        // ruta (ej. de "Centro" a "General" para bajar la tarifa) debe ser
        // rechazado por el guard — esta rama está en `cambioDomicilio()`.
        com.cocinarubi.domain.entity.Ruta rutaOriginal = new com.cocinarubi.domain.entity.Ruta();
        rutaOriginal.setIdRuta(7);
        com.cocinarubi.domain.entity.PedidoDomicilio domPersistido =
                new com.cocinarubi.domain.entity.PedidoDomicilio();
        domPersistido.setRuta(rutaOriginal);

        Pedido mpPagadoDomicilio = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .metodoPagoSecundario(null)
                .tipoPedido(TipoPedido.DOMICILIO)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .pagado(true)
                .confirmadoCocinaEn(null)
                .precioFinalOrden(new BigDecimal("180.00"))
                .pedidoDomicilio(domPersistido)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(mpPagadoDomicilio));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        dto.setTipoPedido(TipoPedido.DOMICILIO);
        com.cocinarubi.presentation.dto.request.PedidoDomicilioDTO domDto =
                new com.cocinarubi.presentation.dto.request.PedidoDomicilioDTO();
        domDto.setIdRuta(99); // ruta distinta a la persistida
        dto.setDomicilio(domDto);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
        assertEquals(MSG_GUARD_SOLO_COMENTARIO, ex.getMessage());
    }

    @Test
    @DisplayName("HU34 - update EFECTIVO pagado edita libremente (solo MP activa el guard)")
    public void update_efectivoPagado_editaLibremente_alcanzaHorario() {
        Pedido efectivoPagado = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .pagado(true)
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(efectivoPagado));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dto.setTipoPedido(TipoPedido.DOMICILIO);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.update(ID_PEDIDO, dto));
        assertTrue(ex.getMessage().contains(MSG_HORARIO_NO_HAY_SERVICIO),
                "EFECTIVO pagado no activa el guard HU34; mensaje real: " + ex.getMessage());
    }

    // ── HU37 — confirmarACocina: auto-impresión para EFECTIVO y MERCADO_PAGO ──

    @Test
    @DisplayName("HU37 - confirmarACocina con pedido MERCADO_PAGO emite PedidoAutoImpresionJefaEvent")
    public void confirmarACocina_pedidoMercadoPago_emiteAutoImpresion_HU37() {
        Pedido pedidoMP = Pedido.builder()
                .idPedido(300)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pagado(true)
                .build();

        pedidoWebService.confirmarACocina(List.of(pedidoMP));

        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoAutoImpresionJefaEvent
                        && ((PedidoAutoImpresionJefaEvent) e).getIdPedido() == 300));
    }

    @Test
    @DisplayName("HU37 - confirmarACocina con pedido EFECTIVO sigue emitiendo (sin regresión)")
    public void confirmarACocina_pedidoEfectivo_emiteAutoImpresion_sinRegresion() {
        Pedido pedidoEfectivo = Pedido.builder()
                .idPedido(301)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .pagado(true)
                .build();

        pedidoWebService.confirmarACocina(List.of(pedidoEfectivo));

        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoAutoImpresionJefaEvent
                        && ((PedidoAutoImpresionJefaEvent) e).getIdPedido() == 301));
    }

    @Test
    @DisplayName("HU37 - confirmarACocina con pedido TRANSFERENCIA NO emite auto-impresión")
    public void confirmarACocina_pedidoTransferencia_noEmiteAutoImpresion() {
        Pedido pedidoTransferencia = Pedido.builder()
                .idPedido(302)
                .metodoPagoPrincipal(MetodoPago.TRANSFERENCIA)
                .pagado(false)
                .build();

        pedidoWebService.confirmarACocina(List.of(pedidoTransferencia));

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    @DisplayName("HU37 - confirmarACocina con lote [MP, EFECTIVO, TRANSFERENCIA] emite exactamente 2 eventos de auto-impresión")
    public void confirmarACocina_loteMixto_emiteSoloMPyEfectivo() {
        Pedido pedidoMP = Pedido.builder().idPedido(303)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO).pagado(true).build();
        Pedido pedidoEfectivo = Pedido.builder().idPedido(304)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO).pagado(true).build();
        Pedido pedidoTransferencia = Pedido.builder().idPedido(305)
                .metodoPagoPrincipal(MetodoPago.TRANSFERENCIA).pagado(false).build();

        pedidoWebService.confirmarACocina(List.of(pedidoMP, pedidoEfectivo, pedidoTransferencia));

        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoAutoImpresionJefaEvent
                        && ((PedidoAutoImpresionJefaEvent) e).getIdPedido() == 303));
        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoAutoImpresionJefaEvent
                        && ((PedidoAutoImpresionJefaEvent) e).getIdPedido() == 304));
        // exactamente 2 — TRANSFERENCIA (305) no cuenta
        verify(eventPublisher, times(2)).publishEvent(
                argThat(e -> e instanceof PedidoAutoImpresionJefaEvent));
    }

    @Test
    @DisplayName("HU37 - confirmarACocina con metodoPago null no emite PedidoAutoImpresionJefaEvent")
    public void confirmarACocina_pedidoConMetodoPagoNull_noEmiteEvento() {
        Pedido pedidoNullPago = Pedido.builder().idPedido(306).build();

        pedidoWebService.confirmarACocina(List.of(pedidoNullPago));

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    @DisplayName("HU37 - confirmarACocina con lista vacía no invoca saveAll ni publica eventos")
    public void confirmarACocina_listaVacia_noInteractuaConRepo() {
        pedidoWebService.confirmarACocina(List.of());

        verify(pedidoRepository, never()).saveAll(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    // ── V78 — snapshot de nombreCliente en Pedido (regresión del bug de sobrescritura) ──

    /**
     * Prepara los stubs mínimos para que {@link PedidoWebService#save(PedidoRequestDTO)}
     * complete el flujo sin tocar DB real. Sirve a los tests que ejercitan la
     * persistencia del snapshot de nombre.
     */
    private void stubFlujoSaveFeliz() {
        lenient().when(altaDemandaService.getEstado()).thenReturn(false);
        HorarioAtencion horarioAbierto = HorarioAtencion.builder()
                .atendiendo(true)
                .horaInicioAtencionComidas(LocalTime.of(0, 0))
                .horaCierreAtencionComidas(LocalTime.of(23, 59))
                .build();
        lenient().when(horarioRepo.findByTipoHorarioAndDiaSemana(any(TipoHorario.class), anyString()))
                .thenReturn(Optional.of(horarioAbierto));
        lenient().when(catalogoPedido.calcularTotal(any())).thenReturn(BigDecimal.TEN);
        lenient().when(pedidoOferta.detectar(any(), any())).thenReturn(List.of());
        lenient().when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(tarifaEspecialRepository.findByIsActiveTrue()).thenReturn(List.of());
        // saveAndFlush simula la asignación de ID que en producción hace
        // GenerationType.IDENTITY: sin un id no-null, el mapper falla al desreferenciar
        // getIdPedido() aguas abajo (p. ej. al construir el PedidoResponseDTO).
        lenient().when(pedidoRepository.saveAndFlush(any(Pedido.class)))
                .thenAnswer(inv -> {
                    Pedido p = inv.getArgument(0);
                    if (p.getIdPedido() == null) {
                        p.setIdPedido(ID_PEDIDO);
                    }
                    return p;
                });
        lenient().when(pedidoOferta.guardar(any(), any()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(transaccionRepository
                        .findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(any(), any()))
                .thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("save - dos pedidos EFECTIVO + PICK_UP del mismo uuid con nombres distintos conservan cada uno su snapshot")
    public void save_dosPedidosMismoUuidConNombresDistintos_cadaUnoConservaSuNombre() {
        // Regresión del bug previo a V78: sincronizarNombreCliente escribía el nombre
        // del último pedido en `cliente.nombre`, y como el mapper leía ese campo como
        // fallback, el pedido anterior repintaba el nombre nuevo al mapearlo. Con el
        // snapshot en `pedido.nombre_cliente`, cada pedido queda con su propio nombre.
        stubFlujoSaveFeliz();

        // Primer pedido: "Ana"
        PedidoRequestDTO dtoAna = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dtoAna.setNombreCliente("Ana");
        PedidoResponseDTO respuestaAna = pedidoWebService.save(dtoAna);

        // Segundo pedido del MISMO uuid, nombre distinto: "Pedro"
        PedidoRequestDTO dtoPedro = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dtoPedro.setNombreCliente("Pedro");
        PedidoResponseDTO respuestaPedro = pedidoWebService.save(dtoPedro);

        // Cada respuesta refleja su propio nombre
        assertEquals("Ana", respuestaAna.getNombreCliente(),
                "El primer pedido debe mapearse con 'Ana'");
        assertEquals("Pedro", respuestaPedro.getNombreCliente(),
                "El segundo pedido debe mapearse con 'Pedro'");

        // Las entidades persistidas también conservan cada una su snapshot, no el del último
        org.mockito.ArgumentCaptor<Pedido> captor = org.mockito.ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository, times(2)).saveAndFlush(captor.capture());
        List<Pedido> persistidos = captor.getAllValues();
        assertEquals("Ana", persistidos.get(0).getNombreCliente(),
                "El pedido de Ana debe haberse persistido con nombre_cliente='Ana'");
        assertEquals("Pedro", persistidos.get(1).getNombreCliente(),
                "El pedido de Pedro debe haberse persistido con nombre_cliente='Pedro'");
        // Mismo uuid en ambos: la relación con Cliente no cambia, solo el snapshot inmutable del pedido
        assertEquals(UUID_CLIENTE, persistidos.get(0).getUuidCliente());
        assertEquals(UUID_CLIENTE, persistidos.get(1).getUuidCliente());

        // Guard explícito contra la reintroducción del bug: PedidoWebService ya no
        // busca el Cliente por uuid para mutarle el nombre. (verificarTokenWeb usa
        // findBySessionTokenHash, no findByUuidCliente.)
        verify(clienteRepository, never()).findByUuidCliente(anyString());
    }

    @Test
    @DisplayName("update - DTO con nombreCliente=null preserva el snapshot persistido (no sobrescribe con null)")
    public void update_dtoConNombreNull_preservaSnapshotPersistido() {
        // Regresión: si el frontend omite `nombreCliente` en el PUT (por ejemplo al
        // editar solo el comentario durante la ventana de 3 min), el snapshot NO debe
        // quedar nulo. Antes de este guard, el service seteaba null y el mapper caía
        // al fallback de Cliente.nombre, reintroduciendo el bug que V78 vino a cerrar.
        stubFlujoSaveFeliz();
        Pedido persistido = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .nombreCliente("Ana")
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(persistido));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dto.setNombreCliente(null);

        pedidoWebService.update(ID_PEDIDO, dto);

        assertEquals("Ana", persistido.getNombreCliente(),
                "Un PUT sin nombre no debe borrar el snapshot original");
    }

    @Test
    @DisplayName("update - DTO con nombreCliente='   ' (blank) preserva el snapshot persistido")
    public void update_dtoConNombreBlank_preservaSnapshotPersistido() {
        // Mismo guard aplicado al caso "" o "  ": un string en blanco no es un nombre válido
        // y no debería reemplazar un nombre real. El helper normalizarNombreCliente colapsa
        // blank a null, y el update entonces preserva el persistido.
        stubFlujoSaveFeliz();
        Pedido persistido = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .nombreCliente("Ana")
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(persistido));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dto.setNombreCliente("   ");

        pedidoWebService.update(ID_PEDIDO, dto);

        assertEquals("Ana", persistido.getNombreCliente(),
                "Un nombre con solo espacios no debe reemplazar el snapshot original");
    }

    @Test
    @DisplayName("update - DTO con nombre real sobrescribe el snapshot (trim + colapso de blanco)")
    public void update_dtoConNombreReal_sobrescribeSnapshotYTrim() {
        // Cliente edita legítimamente su nombre durante la ventana. Se persiste con trim.
        stubFlujoSaveFeliz();
        Pedido persistido = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .nombreCliente("Ana")
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(persistido));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dto.setNombreCliente("  Ana María  ");

        pedidoWebService.update(ID_PEDIDO, dto);

        assertEquals("Ana María", persistido.getNombreCliente(),
                "El nombre debe actualizarse y persistirse sin espacios circundantes");
    }

    @Test
    @DisplayName("HU34 - update MP pagado con short-circuit no altera el snapshot nombreCliente")
    public void update_mpPagado_shortCircuit_preservaNombreCliente() {
        // El short-circuit solo persiste comentario. Este test cierra la puerta a que un
        // refactor futuro agregue accidentalmente `persistido.setNombreCliente(dto.getNombreCliente())`
        // dentro del bloque de short-circuit, perdiendo el snapshot de un pedido ya pagado.
        Pedido persistido = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .metodoPagoSecundario(null)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .pagado(true)
                .confirmadoCocinaEn(null)
                .nombreCliente("Ana")
                .precioFinalOrden(new BigDecimal("150.00"))
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(persistido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        PedidoRequestDTO dto = crearDtoWebPickUp(MetodoPago.MERCADO_PAGO, null);
        // DTO manda otro nombre, pero el short-circuit no debería tocarlo
        dto.setNombreCliente("Pedro");
        dto.setComentario("Extra salsa");

        pedidoWebService.update(ID_PEDIDO, dto);

        assertEquals("Ana", persistido.getNombreCliente(),
                "El snapshot debe permanecer intacto en el short-circuit HU34");
        assertEquals("Extra salsa", persistido.getComentario(),
                "El comentario sí debe actualizarse (único cambio permitido en MP pagado)");
    }

    @Test
    @DisplayName("mapper - pedido sin snapshot propio y uuidCliente null devuelve null (Cliente borrado)")
    public void mapper_pedidoHuerfanoSinSnapshot_devuelveNullSinConsultarCliente() {
        // Pedido web pre-V78 cuyo Cliente fue borrado (uuidCliente=NULL por ON DELETE SET NULL)
        // y que el backfill no pudo alcanzar: no hay fuente de nombre. El mapper debe devolver
        // null de forma determinística — el frontend (mobile y templates ESC/POS) tienen sus
        // propios fallbacks ("Sin nombre", etc.) y no deben recibir el nombre de otro pedido.
        Pedido huerfano = Pedido.builder()
                .idPedido(999)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .uuidCliente(null)
                .nombreCliente(null)
                .build();

        PedidoMapper mapper = new PedidoMapper(clienteRepository, ofertaMapper, transaccionRepository);
        PedidoResponseDTO dto = mapper.toResponseDTO(huerfano);

        org.junit.jupiter.api.Assertions.assertNull(dto.getNombreCliente(),
                "Sin snapshot, sin uuid y sin sub-entidades de cocina, el nombre debe ser null");
        verify(clienteRepository, never()).findByUuidCliente(anyString());
    }

    @Test
    @DisplayName("save - al re-mapear el primer pedido tras persistir el segundo, sigue apareciendo su nombre original")
    public void save_remapearPedidoAnterior_conservaNombreOriginal() {
        // Modela lo que ve el dashboard mobile cuando abre pedidos-en-vivo DESPUÉS
        // del segundo pedido: lee la entidad persistida y la pasa por el mapper.
        // El pedido viejo tiene su propio nombre_cliente y el mapper lo prefiere
        // antes de caer a cliente.nombre (que en el bug original había sido pisado).
        stubFlujoSaveFeliz();

        PedidoRequestDTO dtoAna = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dtoAna.setNombreCliente("Ana");
        pedidoWebService.save(dtoAna);

        PedidoRequestDTO dtoPedro = crearDtoWebPickUp(MetodoPago.EFECTIVO, null);
        dtoPedro.setNombreCliente("Pedro");
        pedidoWebService.save(dtoPedro);

        org.mockito.ArgumentCaptor<Pedido> captor = org.mockito.ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository, times(2)).saveAndFlush(captor.capture());
        Pedido pedidoAnaPersistido = captor.getAllValues().get(0);

        // Re-mapeo del pedido de Ana usando el mismo mapper que consume el controller.
        PedidoMapper mapper = new PedidoMapper(clienteRepository, ofertaMapper, transaccionRepository);
        PedidoResponseDTO remapeado = mapper.toResponseDTO(pedidoAnaPersistido);

        assertEquals("Ana", remapeado.getNombreCliente(),
                "El pedido de Ana debe seguir mapeándose como 'Ana' aunque luego se haya guardado otro con 'Pedro'");
        // El mapper no necesitó caer al fallback de Cliente.nombre: el snapshot
        // propio del pedido es la primera rama del COALESCE.
        verify(clienteRepository, never()).findByUuidCliente(anyString());
    }

    // ── HU35 — eliminar: cliente borra su propio pedido dentro de la ventana de 3 min ──

    @Test
    @DisplayName("HU35 CA1 - eliminar EFECTIVO dentro de ventana borra y emite PedidoWebActualizadoEvent(ELIMINADO)")
    public void eliminar_efectivoDentroDeVentana_borraYEmiteEvento() {
        Pedido efectivoEnVentana = pedidoEnBD(MetodoPago.EFECTIVO, null, null);
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(efectivoEnVentana));

        pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE);

        verify(pedidoRepository).deleteById(ID_PEDIDO);
        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoWebActualizadoEvent
                        && ((PedidoWebActualizadoEvent) e).getTipo() == TipoEventoWeb.ELIMINADO
                        && ((PedidoWebActualizadoEvent) e).getIdsPedidos().contains(ID_PEDIDO)));
        // EFECTIVO no toca MP
        verify(mercadoPagoService, never()).invalidarPreference(any());
    }

    @Test
    @DisplayName("HU35 CA1/CA3 - eliminar MP no pagado invalida preference y borra")
    public void eliminar_mpNoPagadoDentroDeVentana_invalidaPreferenceYBorra() {
        Pedido mpNoPagado = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pagado(false)
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(mpNoPagado));

        pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE);

        verify(mercadoPagoService).invalidarPreference(mpNoPagado);
        verify(pedidoRepository).deleteById(ID_PEDIDO);
        verify(eventPublisher).publishEvent(argThat(
                e -> e instanceof PedidoWebActualizadoEvent
                        && ((PedidoWebActualizadoEvent) e).getTipo() == TipoEventoWeb.ELIMINADO));
    }

    @Test
    @DisplayName("HU35 CA2 - eliminar fuera de ventana (confirmadoCocinaEn != null) lanza 409 y no borra")
    public void eliminar_fueraDeVentana_lanza409() {
        Pedido selladoACocina = pedidoEnBD(MetodoPago.EFECTIVO, null, LocalDateTime.now().minusMinutes(5));
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(selladoACocina));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE));

        assertEquals(HttpStatus.CONFLICT, ex.getHttpStatus());
        assertTrue(ex.getMessage().contains("ventana para cancelar"),
                "Mensaje esperado sobre ventana cerrada; real: " + ex.getMessage());
        verify(pedidoRepository, never()).deleteById(anyInt());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    @DisplayName("HU35 CA4 - eliminar MP pagado lanza 409 (defensa del backend ante front forjado)")
    public void eliminar_mpPagado_lanza409() {
        Pedido mpPagado = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente(UUID_CLIENTE)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .pagado(true)
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(mpPagado));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE));

        assertEquals(HttpStatus.CONFLICT, ex.getHttpStatus());
        verify(mercadoPagoService, never()).invalidarPreference(any());
        verify(pedidoRepository, never()).deleteById(anyInt());
    }

    @Test
    @DisplayName("HU35 CA5 - eliminar pedido ajeno lanza 404 (no 403, para no revelar existencia)")
    public void eliminar_pedidoAjeno_lanza404() {
        Pedido deOtroCliente = Pedido.builder()
                .idPedido(ID_PEDIDO)
                .uuidCliente("uuid-de-otro-cliente")
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .confirmadoCocinaEn(null)
                .build();
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(deOtroCliente));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE));

        // 404, no 403: mismo status que cuando no existe, para no confirmarle a un
        // atacante que el ID es valido. Ver CA5 de la HU.
        assertEquals(HttpStatus.NOT_FOUND, ex.getHttpStatus());
        verify(pedidoRepository, never()).deleteById(anyInt());
    }

    @Test
    @DisplayName("HU35 CA5 - eliminar pedido inexistente lanza 404 con el mismo mensaje que 'ajeno'")
    public void eliminar_pedidoInexistente_lanza404() {
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> pedidoWebService.eliminar(ID_PEDIDO, UUID_CLIENTE));

        assertEquals(HttpStatus.NOT_FOUND, ex.getHttpStatus());
        verify(pedidoRepository, never()).deleteById(anyInt());
    }
}
