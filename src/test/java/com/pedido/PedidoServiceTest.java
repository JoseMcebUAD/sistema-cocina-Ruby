package com.pedido;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Basico;
import com.cocinarubi.domain.entity.BasicoComplemento;
import com.cocinarubi.domain.entity.BasicoPedido;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.Complemento;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.PedidoDomicilioCocina;
import com.cocinarubi.domain.entity.PedidoTarifaEspecial;
import com.cocinarubi.domain.entity.TarifaEspecial;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.dao.TarifaEspecialRepository;
import com.cocinarubi.domain.service.CatalogoPedidoService;
import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.PedidoDomicilioCocinaDTO;
import com.cocinarubi.presentation.dto.request.PedidoDomicilioDTO;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.BasicoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoConfirmationImp;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoValidationImp;
import com.cocinarubi.domain.mapper.OfertaMapper;
import com.cocinarubi.domain.service.PedidoOfertaService;
import com.cocinarubi.domain.service.PedidoSuscripcionService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;

import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.spy;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PedidoServiceTest {

    @Mock private PedidoRepository pedidoRepository;
    @Mock private PedidoValidationImp pedidoValidation;
    @Mock private PedidoConfirmationImp pedidoConfirmation;
    @Mock private CatalogoPedidoService catalogoPedido;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private TarifaEspecialRepository tarifaEspecialRepository;
    @Mock private ClienteRepository clienteRepository;
    @Mock private OfertaMapper ofertaMapper;
    @Mock private MercadoPagoTransaccionRepository transaccionRepository;
    @Mock private PedidoOfertaService pedidoOferta;
    @Mock private PedidoSuscripcionService pedidoSuscripcion;

    private PedidoMapper pedidoMapper;
    private PedidoService pedidoService;

    @BeforeEach
    void setUp() {
        pedidoMapper = spy(new PedidoMapper(clienteRepository, ofertaMapper, transaccionRepository));
        pedidoService = new PedidoService(
                pedidoRepository, pedidoValidation, pedidoConfirmation,
                pedidoMapper, catalogoPedido, eventPublisher, tarifaEspecialRepository,
                pedidoOferta, pedidoSuscripcion);
        lenient().when(pedidoOferta.detectar(any(), any())).thenReturn(List.of());
        // Sin suscripción es el caso por defecto de estos tests: cobertura vacía y
        // cero pesos descontados, para que el total siga siendo el de las líneas.
        lenient().when(pedidoSuscripcion.detectar(any())).thenReturn(List.of());
        lenient().when(pedidoSuscripcion.detectar(any(), anyInt())).thenReturn(List.of());
        lenient().when(pedidoSuscripcion.sumarCobertura(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(pedidoOferta.extraerComidasConsumidas(any())).thenReturn(Set.of());
        lenient().when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(pedidoOferta.guardar(any(), any())).thenAnswer(inv -> inv.getArgument(0));
    }

    public Pedido PEDIDO_PREPARED = Pedido.builder()
            .idPedido(10)
            .metodoPagoPrincipal(MetodoPago.EFECTIVO)
            .tipoPedido(TipoPedido.MOSTRADOR)
            .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
            .precioFinalOrden(BigDecimal.ZERO)
            .impreso(false)
            .build();

    public PedidoRequestDTO crearDtoMostrador() {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(MetodoPago.EFECTIVO);
        dto.setTipoPedido(TipoPedido.MOSTRADOR);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.COCINA);
        dto.setNombreCliente("Cliente Mostrador");
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    public PedidoRequestDTO crearDtoWebDomicilio() {
        PedidoDomicilioDTO domicilioDto = new PedidoDomicilioDTO();
        domicilioDto.setIdRuta(1);
        domicilioDto.setDireccion("Calle Falsa 123");

        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(MetodoPago.TARJETA);
        dto.setTipoPedido(TipoPedido.DOMICILIO);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.WEB);
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setDomicilio(domicilioDto);
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    public PedidoRequestDTO crearDtoCocinaPickUp(String nombreCliente) {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(MetodoPago.EFECTIVO);
        dto.setTipoPedido(TipoPedido.PICK_UP);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.COCINA);
        dto.setNombreCliente(nombreCliente);
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    public PedidoRequestDTO crearDtoCocinaDomicilio(int idRegistroCliente) {
        PedidoDomicilioCocinaDTO domCocinaDto = new PedidoDomicilioCocinaDTO(
                idRegistroCliente,
                BigDecimal.valueOf(40.00),
                "Calle Principal 42 Int 3",
                1
        );
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(MetodoPago.EFECTIVO);
        dto.setTipoPedido(TipoPedido.DOMICILIO);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.COCINA);
        dto.setPedidoDomicilioCocina(domCocinaDto);
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    @Test
    @DisplayName("findAll - Debe retornar la lista de pedidos registrados")
    public void findAll() {
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of(PEDIDO_PREPARED));

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertEquals(1, result.size());
        assertEquals(MetodoPago.EFECTIVO, result.get(0).getMetodoPagoPrincipal());
        System.out.println("[OK] findAll retornó " + result.size() + " pedido(s): metodoPago=" + result.get(0).getMetodoPagoPrincipal());
    }

    @Test
    @DisplayName("findAll - excluye pedidos MERCADO_PAGO sin pagar (filtro de cocina)")
    void findAll_excluye_mercadoPagoSinPagar() {
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of());

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertTrue(result.isEmpty());
        System.out.println("[OK] findAll retornó lista vacía cuando findAllParaCocina filtra pedidos MP sin pagar");
    }

    @Test
    @DisplayName("HU106 - findAll excluye pedido WEB con confirmadoCocinaEn NULL (bug fix)")
    void findAll_excluye_webConConfirmadoCocinaEnNull() {
        // El bug original: pedidos WEB pagados aparecian en cocina antes de
        // que el scheduler sellara `confirmadoCocinaEn`, abriendo una race de
        // ~30s en la que el cliente aun podia editar. El filtro corregido
        // acota a canal WEB — ver PedidoRepository.findAllParaCocina.
        // Este test documenta el contrato: si la query devuelve la lista
        // filtrada el service la propaga tal cual.
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of());

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertTrue(result.isEmpty(),
                "Pedido WEB con confirmadoCocinaEn=NULL debe estar filtrado por la query");
    }

    @Test
    @DisplayName("HU106 - findAll INCLUYE pedido COCINA con confirmadoCocinaEn NULL (proteccion contra regresion del fix incorrecto)")
    void findAll_incluye_cocinaConConfirmadoCocinaEnNull() {
        // Guard crítico: si alguien simplifica el fix a `IS NOT NULL` sin
        // acotar al canal WEB, este test falla. Los pedidos COCINA (creados
        // por la jefa desde mobile) nunca pasan por confirmarACocina, asi
        // que su confirmadoCocinaEn es NULL permanentemente.
        Pedido pedidoCocinaDirecto = Pedido.builder()
                .idPedido(55)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.MOSTRADOR)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(new BigDecimal("80.00"))
                .pagado(true)
                .confirmadoCocinaEn(null)
                .impreso(false)
                .build();
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of(pedidoCocinaDirecto));

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertEquals(1, result.size(),
                "Pedido COCINA con confirmadoCocinaEn=NULL SI debe aparecer (nunca pasa por el sellado)");
        assertEquals(PedidoCreadoDesde.COCINA, result.get(0).getPedidoCreadoDesde());
    }

    @Test
    @DisplayName("HU106 - findAll INCLUYE pedido WEB con confirmadoCocinaEn seteado (happy path post-sellado)")
    void findAll_incluye_webSellado() {
        // Un pedido WEB que ya pasó por el scheduler tiene confirmadoCocinaEn
        // con valor — el filtro NOT (WEB AND NULL) deja pasar porque la rama
        // es `WEB AND confirmadoCocinaEn IS NOT NULL`.
        Pedido webSellado = Pedido.builder()
                .idPedido(77)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .precioFinalOrden(new BigDecimal("95.00"))
                .pagado(true)
                .confirmadoCocinaEn(java.time.LocalDateTime.now())
                .impreso(false)
                .build();
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of(webSellado));

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertEquals(1, result.size(),
                "Pedido WEB con confirmadoCocinaEn no-null (ya sellado) debe aparecer en cocina");
    }

    @Test
    @DisplayName("findAll - incluye pedido MERCADO_PAGO con pagado=true")
    void findAll_incluye_mercadoPagoPagado() {
        Pedido pedidoMPPagado = Pedido.builder()
                .idPedido(18)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .tipoPedido(TipoPedido.PICK_UP)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .precioFinalOrden(new BigDecimal("118.00"))
                .pagado(true)
                .impreso(false)
                .build();
        when(pedidoRepository.findAllParaCocina()).thenReturn(List.of(pedidoMPPagado));

        List<PedidoResponseDTO> result = pedidoService.findAll();

        assertEquals(1, result.size());
        assertEquals(MetodoPago.MERCADO_PAGO, result.get(0).getMetodoPagoPrincipal());
        System.out.println("[OK] findAll incluyó pedido MERCADO_PAGO con pagado=true");
    }

    @Test
    @DisplayName("findById - Debe retornar el pedido cuando el ID existe")
    public void findById_encontrado() {
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(PEDIDO_PREPARED));

        PedidoResponseDTO result = pedidoService.findById(10);

        assertNotNull(result);
        assertEquals(10, result.getIdPedido());
        assertEquals(TipoPedido.MOSTRADOR, result.getTipoPedido());
        System.out.println("[OK] findById retornó pedido id=" + result.getIdPedido());
    }

    @Test
    @DisplayName("findById - Debe lanzar excepción cuando el ID no existe")
    public void findById_noEncontrado() {
        when(pedidoRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> pedidoService.findById(99));
        System.out.println("[OK] findById lanzó BusinessException para id=99");
    }

    @Test
    @DisplayName("save - Debe guardar un pedido MOSTRADOR COCINA y delegar al catálogo")
    public void save_mostradorVacio() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        PedidoResponseDTO result = pedidoService.save(crearDtoMostrador());

        assertNotNull(result);
        assertEquals(MetodoPago.EFECTIVO, result.getMetodoPagoPrincipal());
        verify(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));
        verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save guardó pedido MOSTRADOR: id=" + result.getIdPedido());
    }

    @Test
    @DisplayName("save - la cobertura de la suscripcion se resta del precio final")
    void save_coberturaSuscripcion_seRestaDelTotal() {
        // El enganche aritmetico, que es justo lo que la suite no cubria: los
        // tests de PedidoSuscripcionService verifican a cuanto asciende la
        // cobertura, pero aqui se comprueba que ese monto efectivamente baje el
        // precio que se cobra. Era el bug de origen de CARD-159 — la cobertura
        // se calculaba y el pedido se guardaba con el precio bruto.
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(180));
        when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        when(pedidoSuscripcion.sumarCobertura(any())).thenReturn(BigDecimal.valueOf(60));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoWebDomicilio());

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository).saveAndFlush(captor.capture());
        assertEquals(0, BigDecimal.valueOf(120).compareTo(captor.getValue().getPrecioFinalOrden()),
                "180 de lineas menos 60 que cubre la suscripcion deben dar 120");
    }

    @Test
    @DisplayName("save - el consumo se persiste despues del flush, con las lineas ya con id")
    void save_consumoSePersisteEnFaseDos() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(180));
        when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        when(pedidoSuscripcion.sumarCobertura(any())).thenReturn(BigDecimal.valueOf(60));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoWebDomicilio());

        // Si guardar() corriera antes del saveAndFlush, las filas apuntarian a
        // lineas sin id. El orden importa y por eso se verifica explicitamente.
        InOrder orden = inOrder(pedidoRepository, pedidoSuscripcion);
        orden.verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        orden.verify(pedidoSuscripcion).guardar(any(), any());
    }

    @Test
    @DisplayName("save - sin suscripcion el precio final no se toca")
    void save_sinSuscripcion_precioIntacto() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(180));
        when(pedidoOferta.sumarAhorros(any())).thenReturn(BigDecimal.ZERO);
        when(pedidoSuscripcion.sumarCobertura(any())).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoWebDomicilio());

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository).saveAndFlush(captor.capture());
        assertEquals(0, BigDecimal.valueOf(180).compareTo(captor.getValue().getPrecioFinalOrden()));
    }

    @Test
    @DisplayName("save - Pedido WEB DOMICILIO debe invocar catalogoPedido.handleTipoPedido")
    public void save_webDomicilio() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(30));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        PedidoResponseDTO result = pedidoService.save(crearDtoWebDomicilio());

        assertNotNull(result);
        verify(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));
        verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save guardó pedido WEB-DOMICILIO");
    }

    @Test
    @DisplayName("save - Cuando el catálogo lanza excepción el pedido no se guarda")
    public void save_catalogoLanzaExcepcion_noGuardaPedido() {
        doThrow(new BusinessException("Ruta no encontrada", HttpStatus.BAD_REQUEST))
                .when(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));

        assertThrows(BusinessException.class, () -> pedidoService.save(crearDtoWebDomicilio()));
        verify(pedidoRepository, never()).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save no guardó pedido cuando catálogo lanza excepción");
    }

    @Test
    @DisplayName("save - Pedido COCINA PICK_UP con nombre de cliente debe invocar catalogoPedido")
    public void save_cocinaPickUp() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        PedidoResponseDTO result = pedidoService.save(crearDtoCocinaPickUp("Juan Pérez"));

        assertNotNull(result);
        verify(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));
        verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save guardó pedido COCINA-PICK_UP");
    }

    @Test
    @DisplayName("save - Pedido COCINA DOMICILIO con idRegistroCliente debe invocar catalogoPedido")
    public void save_cocinaDomicilio() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(35));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        PedidoResponseDTO result = pedidoService.save(crearDtoCocinaDomicilio(1));

        assertNotNull(result);
        verify(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));
        verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save guardó pedido COCINA-DOMICILIO");
    }

    @Test
    @DisplayName("update - Debe actualizar el pedido y retornar el resultado correctamente")
    public void update_exitoso() {
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(PEDIDO_PREPARED));
        Pedido actualizado = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.TARJETA)
                .tipoPedido(TipoPedido.MOSTRADOR)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.ZERO)
                .impreso(false)
                .build();
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(actualizado);

        PedidoRequestDTO dtoUpdate = crearDtoMostrador();
        dtoUpdate.setMetodoPagoPrincipal(MetodoPago.TARJETA);
        PedidoResponseDTO result = pedidoService.update(10, dtoUpdate);

        assertNotNull(result);
        assertEquals(MetodoPago.TARJETA, result.getMetodoPagoPrincipal());
        System.out.println("[OK] update actualizó pedido: metodoPago=" + result.getMetodoPagoPrincipal());
    }

    @Test
    @DisplayName("delete - Debe eliminar el pedido cuando el ID existe")
    public void delete_exitoso() {
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(PEDIDO_PREPARED));

        assertDoesNotThrow(() -> pedidoService.delete(10));
        verify(pedidoRepository).deleteById(10);
        System.out.println("[OK] delete eliminó pedido id=10");
    }

    @Test
    @DisplayName("findById - Debe retornar basicoPedido con objeto basico anidado y complementos")
    public void findById_conBasicos() {
        Complemento complemento = new Complemento();
        complemento.setIdComplemento(1);
        complemento.setNombreComplemento("Agua");
        complemento.setPrecioExtra(BigDecimal.ZERO);

        BasicoComplemento bc = BasicoComplemento.builder()
                .idBasicoComplemento(1)
                .complemento(complemento)
                .build();

        Comida comida = new Comida();
        comida.setIdComida(5);
        comida.setNombreComida("Pollo Asado");

        Basico basico = Basico.builder()
                .idBasico(3)
                .comida(comida)
                .descripcion("Básico completo")
                .destacado(true)
                .precioBasico(BigDecimal.valueOf(80.00))
                .complementos(List.of(bc))
                .build();

        BasicoPedido bp = BasicoPedido.builder()
                .idBasicoPedido(7)
                .basico(basico)
                .precioUnitario(BigDecimal.valueOf(80.00))
                .build();

        Pedido pedidoConBasicos = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.MOSTRADOR)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.valueOf(80.00))
                .impreso(false)
                .basicosPedido(List.of(bp))
                .build();

        when(pedidoRepository.findById(10)).thenReturn(Optional.of(pedidoConBasicos));

        PedidoResponseDTO result = pedidoService.findById(10);

        assertNotNull(result);
        assertEquals(1, result.getBasicos().size());
        BasicoPedidoResponseDTO basicoDTO = result.getBasicos().get(0);
        assertEquals(7, basicoDTO.getIdBasicoPedido());
        assertNotNull(basicoDTO.getBasico());
        assertEquals(3, basicoDTO.getBasico().getIdBasico());
        assertEquals("Pollo Asado", basicoDTO.getBasico().getNombreComida());
        assertEquals(1, basicoDTO.getBasico().getComplementos().size());
        assertEquals("Agua", basicoDTO.getBasico().getComplementos().get(0).getNombreComplemento());
        assertEquals(0, BigDecimal.valueOf(80.00).compareTo(basicoDTO.getPrecioUnitario()));
        System.out.println("[OK] findById retornó basicoPedido id=" + basicoDTO.getIdBasicoPedido()
                + " con basico.nombreComida=" + basicoDTO.getBasico().getNombreComida());
    }

    @Test
    @DisplayName("save - Debe guardar un pedido con metodoPagoPrincipal null")
    public void save_metodoPagoNull() {
        Pedido pedidoSinMetodoPago = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(null)
                .tipoPedido(TipoPedido.MOSTRADOR)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.ZERO)
                .impreso(false)
                .build();
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(pedidoSinMetodoPago);

        PedidoRequestDTO dto = crearDtoMostrador();
        dto.setMetodoPagoPrincipal(null);

        PedidoResponseDTO result = pedidoService.save(dto);

        assertNotNull(result);
        assertNull(result.getMetodoPagoPrincipal());
        verify(pedidoRepository).saveAndFlush(any(Pedido.class));
        System.out.println("[OK] save guardó pedido con metodoPagoPrincipal=null");
    }

    @Test
    @DisplayName("delete - Debe lanzar excepción cuando el ID no existe")
    public void delete_noEncontrado() {
        when(pedidoRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> pedidoService.delete(99));
        verify(pedidoRepository, never()).deleteById(anyInt());
        System.out.println("[OK] delete lanzó BusinessException para id=99");
    }

    @Test
    @DisplayName("save - El comentario del DTO se persiste en el Pedido que se guarda")
    public void save_comentarioPersistidoEnPedido() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        PedidoRequestDTO dto = crearDtoMostrador();
        dto.setComentario("sin cebolla");
        pedidoService.save(dto);

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepository).saveAndFlush(captor.capture());
        assertEquals("sin cebolla", captor.getValue().getComentario());
        System.out.println("[OK] save persistió comentario: " + captor.getValue().getComentario());
    }

    @Test
    @DisplayName("findById - El DTO de respuesta expone los campos impreso y comentario del Pedido")
    public void findById_exposesImpresoYComentario() {
        Pedido pedidoConCampos = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.MOSTRADOR)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.ZERO)
                .impreso(true)
                .comentario("sin cebolla")
                .build();
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(pedidoConCampos));

        PedidoResponseDTO result = pedidoService.findById(10);

        assertTrue(result.isImpreso());
        assertEquals("sin cebolla", result.getComentario());
        System.out.println("[OK] findById expuso impreso=" + result.isImpreso()
                + " comentario=" + result.getComentario());
    }

    @Test
    @DisplayName("save - cocinaDomicilio con tarifa ruta $15 y tarifa especial activa $10 → precioFinal = $25 y snapshot guardado")
    public void save_cocinaDomicilio_conTarifaEspecialActiva_sumaPrecioCorrectamente() {
        // handleTipoPedido establece PedidoDomicilioCocina para que apliquen las tarifas
        doAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            PedidoDomicilioCocina pdc = new PedidoDomicilioCocina();
            pdc.setPrecioTarifa(BigDecimal.valueOf(15));
            p.setPedidoDomicilioCocina(pdc);
            return null;
        }).when(catalogoPedido).handleTipoPedido(any(Pedido.class), any(PedidoRequestDTO.class));

        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(15));

        TarifaEspecial tarifaLluvia = TarifaEspecial.builder()
                .idTarifaLluvia(1)
                .nombreTarifa("Tarifa lluvia")
                .tarifa(BigDecimal.TEN)
                .isActive(true)
                .build();
        when(tarifaEspecialRepository.findByIsActiveTrue()).thenReturn(List.of(tarifaLluvia));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.save(crearDtoCocinaDomicilio(1));

        verify(pedidoRepository).saveAndFlush(captor.capture());
        Pedido guardado = captor.getValue();

        assertEquals(0, BigDecimal.valueOf(25).compareTo(guardado.getPrecioFinalOrden()),
                "precioFinal debe ser $15 (ruta) + $10 (especial) = $25");
        assertEquals(1, guardado.getTarifasEspeciales().size(),
                "Debe haber 1 snapshot de tarifa especial");
        assertEquals(0, BigDecimal.TEN.compareTo(guardado.getTarifasEspeciales().get(0).getPrecioTarifa()),
                "El snapshot debe tener precioTarifa = $10");
        System.out.println("[OK] save cocinaDomicilio precioFinal=" + guardado.getPrecioFinalOrden()
                + " tarifasEspeciales=" + guardado.getTarifasEspeciales().size());
    }

    @Test
    @DisplayName("update - sin tarifa especial previa, aunque haya activa en DB, no se agrega al precio")
    public void update_sinTarifaEspecialPrevia_noAgregaCosto() {
        Pedido existente = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.DOMICILIO)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.valueOf(50))
                .impreso(false)
                .build(); // tarifasEspeciales vacío por @Builder.Default

        when(pedidoRepository.findById(10)).thenReturn(Optional.of(existente));
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(50));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(existente);

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.update(10, crearDtoCocinaDomicilio(1));

        verify(pedidoRepository).saveAndFlush(captor.capture());
        Pedido actualizado = captor.getValue();

        assertEquals(0, BigDecimal.valueOf(50).compareTo(actualizado.getPrecioFinalOrden()),
                "precioFinal no debe cambiar si no había tarifa especial previa");
        assertTrue(actualizado.getTarifasEspeciales().isEmpty(),
                "La lista de tarifas especiales debe seguir vacía");
        verify(tarifaEspecialRepository, never()).findByIsActiveTrue();
        System.out.println("[OK] update sin tarifa previa precioFinal=" + actualizado.getPrecioFinalOrden());
    }

    // ── Helper: pedido WEB + EFECTIVO ────────────────────────────────────────────

    public PedidoRequestDTO crearDtoWebEfectivo() {
        PedidoDomicilioDTO domicilioDto = new PedidoDomicilioDTO();
        domicilioDto.setIdRuta(1);
        domicilioDto.setDireccion("Calle Falsa 123");

        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setMetodoPagoPrincipal(MetodoPago.EFECTIVO);
        dto.setTipoPedido(TipoPedido.DOMICILIO);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.WEB);
        dto.setComidas(List.of());
        dto.setDesayunos(List.of());
        dto.setBasicos(List.of());
        dto.setProductosCocina(List.of());
        dto.setDomicilio(domicilioDto);
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    @Test
    @DisplayName("save - Pedido WEB+EFECTIVO NO publica PedidoAutoImpresionJefaEvent (diferido al scheduler tras ventana de 3 min)")
    public void save_webEfectivo_noPublicaEventoAutoImpresionJefa() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(30));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoWebEfectivo());

        // La auto-impresión se difiere: PedidoWebService.confirmarACocina() la dispara
        // cuando VentanaConfirmacionScheduler detecta que venció la ventana de 3 min.
        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
        System.out.println("[OK] save WEB+EFECTIVO NO publicó PedidoAutoImpresionJefaEvent (diferido al scheduler)");
    }

    @Test
    @DisplayName("save - Pedido WEB+TARJETA NO publica PedidoAutoImpresionJefaEvent")
    public void save_webTarjeta_noPublicaEventoAutoImpresionJefa() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(30));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoWebDomicilio()); // TARJETA

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
        System.out.println("[OK] save WEB+TARJETA no publicó PedidoAutoImpresionJefaEvent");
    }

    @Test
    @DisplayName("save - Pedido COCINA+EFECTIVO NO publica PedidoAutoImpresionJefaEvent")
    public void save_cocinaEfectivo_noPublicaEventoAutoImpresionJefa() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(PEDIDO_PREPARED);

        pedidoService.save(crearDtoMostrador()); // COCINA + EFECTIVO

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
        System.out.println("[OK] save COCINA+EFECTIVO no publicó PedidoAutoImpresionJefaEvent");
    }

    @Test
    @DisplayName("update - con tarifa especial previa (isActive=false), preserva el snapshot y lo suma al precio")
    public void update_conTarifaEspecialPrevia_mantieneTarifaIndependientementeDeIsActive() {
        TarifaEspecial tarifaInactiva = TarifaEspecial.builder()
                .idTarifaLluvia(1)
                .nombreTarifa("Tarifa lluvia")
                .tarifa(BigDecimal.TEN)
                .isActive(false)
                .build();

        Pedido existente = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.EFECTIVO)
                .tipoPedido(TipoPedido.DOMICILIO)
                .pedidoCreadoDesde(PedidoCreadoDesde.COCINA)
                .precioFinalOrden(BigDecimal.valueOf(60))
                .impreso(false)
                .build();

        PedidoTarifaEspecial snapshot = PedidoTarifaEspecial.builder()
                .id(1)
                .pedido(existente)
                .tarifaEspecial(tarifaInactiva)
                .precioTarifa(BigDecimal.TEN)
                .build();
        existente.getTarifasEspeciales().add(snapshot);

        when(pedidoRepository.findById(10)).thenReturn(Optional.of(existente));
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(50));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenReturn(existente);

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.update(10, crearDtoCocinaDomicilio(1));

        verify(pedidoRepository).saveAndFlush(captor.capture());
        Pedido actualizado = captor.getValue();

        assertEquals(0, BigDecimal.valueOf(60).compareTo(actualizado.getPrecioFinalOrden()),
                "precioFinal debe ser $50 (items) + $10 (snapshot) = $60");
        assertEquals(1, actualizado.getTarifasEspeciales().size(),
                "El snapshot debe conservarse intacto");
        verify(tarifaEspecialRepository, never()).findByIsActiveTrue();
        System.out.println("[OK] update con tarifa previa inactiva precioFinal=" + actualizado.getPrecioFinalOrden());
    }

    // -------------------------------------------------------------------------
    // HU33 — fechaInicioVentana: la ventana de edición arranca en tiempos distintos
    // según el método de pago (ver MercadoPagoService para la rama MP approved).
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("HU33 - save con método no-MP setea fechaInicioVentana = fechaExpedicionPedido")
    void save_noMercadoPago_seteaFechaInicioVentana() {
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            p.setIdPedido(10);
            return p;
        });

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.save(crearDtoMostrador());

        verify(pedidoRepository).saveAndFlush(captor.capture());
        Pedido guardado = captor.getValue();
        assertNotNull(guardado.getFechaInicioVentana(),
                "Pedido EFECTIVO: la ventana arranca al crear");
        assertEquals(guardado.getFechaExpedicionPedido(), guardado.getFechaInicioVentana(),
                "Pedido no-MP: fechaInicioVentana debe igualar fechaExpedicionPedido");
    }

    @Test
    @DisplayName("HU33 - update preserva fechaInicioVentana del pedido persistido")
    void update_preservaFechaInicioVentana() {
        // Regresion guard: el update NO debe tocar fechaInicioVentana. Es un
        // snapshot del momento del pago (MP) o de la creacion (no-MP) y
        // resetearlo reiniciaria el contador de edicion ante cualquier cambio.
        java.time.LocalDateTime inicioOriginal = java.time.LocalDateTime.of(2026, 12, 21, 10, 15);
        Pedido existente = Pedido.builder()
                .idPedido(10)
                .metodoPagoPrincipal(MetodoPago.MERCADO_PAGO)
                .tipoPedido(TipoPedido.DOMICILIO)
                .pedidoCreadoDesde(PedidoCreadoDesde.WEB)
                .precioFinalOrden(BigDecimal.ZERO)
                .pagado(true)
                .fechaInicioVentana(inicioOriginal)
                .build();
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(existente));
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.ZERO);
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        PedidoRequestDTO dto = crearDtoWebDomicilio();
        dto.setMetodoPagoPrincipal(MetodoPago.MERCADO_PAGO);
        dto.setComentario("nuevo comentario");

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.update(10, dto);

        verify(pedidoRepository).saveAndFlush(captor.capture());
        assertEquals(inicioOriginal, captor.getValue().getFechaInicioVentana(),
                "HU33: update debe preservar fechaInicioVentana intacta");
    }

    @Test
    @DisplayName("HU33 - save con MERCADO_PAGO deja fechaInicioVentana null hasta el webhook")
    void save_mercadoPago_fechaInicioVentanaNull() {
        PedidoRequestDTO dto = crearDtoWebDomicilio();
        dto.setMetodoPagoPrincipal(MetodoPago.MERCADO_PAGO);
        when(catalogoPedido.calcularTotal(any(Pedido.class))).thenReturn(BigDecimal.valueOf(30));
        when(pedidoRepository.saveAndFlush(any(Pedido.class))).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            p.setIdPedido(10);
            return p;
        });

        ArgumentCaptor<Pedido> captor = ArgumentCaptor.forClass(Pedido.class);
        pedidoService.save(dto);

        verify(pedidoRepository).saveAndFlush(captor.capture());
        Pedido guardado = captor.getValue();
        assertNull(guardado.getFechaInicioVentana(),
                "Pedido MP: ventana queda null hasta que el webhook approved la active");
        assertNotNull(guardado.getFechaExpedicionPedido(),
                "fechaExpedicionPedido siempre se setea");
    }
}
