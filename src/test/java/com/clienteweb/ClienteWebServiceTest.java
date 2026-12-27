package com.clienteweb;

import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.OrdenRuta;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.Ruta;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.ClienteWebService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios para {@link ClienteWebService} — cubre la lógica de enrutamiento
 * de {@code ultimosPedidos}: invitado (solo uuid) vs cliente con cuenta (historial
 * combinado multi-dispositivo).
 * Capa: Service — test con Mockito, sin Spring context ni base de datos.
 */
@ExtendWith(MockitoExtension.class)
public class ClienteWebServiceTest {

    @Mock private ClienteRepository clienteRepository;
    @Mock private RutaRepository rutaRepository;
    @Mock private RutaService rutaService;
    @Mock private PedidoRepository pedidoRepository;
    @Mock private PedidoMapper pedidoMapper;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private ClienteCuentaWebRepository cuentaClienteWebRepository;
    @Mock private PasswordEncoder passwordEncoder;

    private ClienteWebService service;

    private static final String UUID_CLIENTE    = "uuid-dispositivo-test";
    private static final Integer ID_USUARIO_WEB = 99;
    private static final Pageable PAGEABLE      = PageRequest.of(0, 10);

    @BeforeEach
    void setUp() {
        service = new ClienteWebService(
                clienteRepository, rutaRepository, rutaService,
                pedidoRepository, pedidoMapper, eventPublisher,
                cuentaClienteWebRepository, passwordEncoder);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Page<Pedido> paginaConUno() {
        return new PageImpl<>(List.of(new Pedido()), PAGEABLE, 1);
    }

    private Page<Pedido> paginaVacia() {
        return new PageImpl<>(Collections.emptyList(), PAGEABLE, 0);
    }

    /** Dispositivo tal como lo deja el logout: sin cuenta abierta. */
    private void dispositivoInvitado() {
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE))
                .thenReturn(Optional.of(Cliente.builder().uuidCliente(UUID_CLIENTE).build()));
    }

    /** Dispositivo con sesión de cuenta abierta. */
    private void dispositivoConSesionDeCuenta() {
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE))
                .thenReturn(Optional.of(Cliente.builder()
                        .uuidCliente(UUID_CLIENTE)
                        .idCuentaClienteWeb(ID_USUARIO_WEB)
                        .build()));
    }

    // ── ultimosPedidos: routing invitado vs cuenta ───────────────────────────

    @Test
    @DisplayName("Invitado: sin cuenta abierta → usa findPorUuidClientePaginado (solo dispositivo)")
    void ultimosPedidos_invitado_usaQueryDeDispositivo() {
        // El servicio aplica cap a MAX_SIZE_ANONIMO=5; PAGEABLE tiene size 10 → llega size 5
        Pageable pageableAnonimo = PageRequest.of(0, 5);
        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(Collections.emptyList());
        when(pedidoRepository.findPorUuidClientePaginado(UUID_CLIENTE, pageableAnonimo))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        // Debe usar la query simple de dispositivo con el pageable recortado
        verify(pedidoRepository).findPorUuidClientePaginado(UUID_CLIENTE, pageableAnonimo);
        // Nunca debe llamar al historial combinado
        verify(pedidoRepository, never())
                .findPorUuidClienteOIdUsuarioWeb(anyString(), any(), any());
    }

    @Test
    @DisplayName("Con cuenta abierta → usa findPorUuidClienteOIdUsuarioWeb")
    void ultimosPedidos_conCuenta_usaQueryCombinada() {
        dispositivoConSesionDeCuenta();
        when(pedidoRepository.findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, PAGEABLE))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        // Debe usar la query combinada con el idUsuarioWeb encontrado
        verify(pedidoRepository)
                .findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, PAGEABLE);
        // Nunca debe usar la query simple de dispositivo
        verify(pedidoRepository, never())
                .findPorUuidClientePaginado(anyString(), any());
    }

    @Test
    @DisplayName("Con cuenta: el Page resultante incluye pedidos de otros dispositivos")
    void ultimosPedidos_conCuenta_incluyePedidosDeOtroDispositivo() {
        Pedido pedidoDeOtroDispositivo = new Pedido();
        Page<Pedido> paginaCombinada = new PageImpl<>(
                List.of(pedidoDeOtroDispositivo), PAGEABLE, 1);

        dispositivoConSesionDeCuenta();
        when(pedidoRepository.findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, PAGEABLE))
                .thenReturn(paginaCombinada);
        PedidoResponseDTO dto = new PedidoResponseDTO();
        dto.setIdPedido(1);
        when(pedidoMapper.toResponseDTO(pedidoDeOtroDispositivo)).thenReturn(dto);

        Page<PedidoResponseDTO> resultado = service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        assertEquals(1, resultado.getTotalElements(),
                "Debe devolver el pedido del otro dispositivo");
    }

    @Test
    @DisplayName("ultimosPedidosCuenta respeta el Pageable recibido (no hardcodea tamaño)")
    void ultimosPedidosCuenta_respetaPageable() {
        Pageable paginaDos = PageRequest.of(1, 5);

        when(pedidoRepository.findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, paginaDos))
                .thenReturn(paginaVacia());

        service.ultimosPedidosCuenta(UUID_CLIENTE, ID_USUARIO_WEB, paginaDos);

        // La query debe recibir el mismo Pageable que llegó, sin modificarlo
        verify(pedidoRepository)
                .findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, paginaDos);
    }

    @Test
    @DisplayName("Invitado: el size se topa en 5 aunque pidan más (no se puede bypassear)")
    void ultimosPedidos_invitado_topaElSize() {
        dispositivoInvitado();
        when(pedidoRepository.findPorUuidClientePaginado(anyString(), any()))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PageRequest.of(0, 100));

        // El tope vale aunque el cliente llame al endpoint con ?size=100
        verify(pedidoRepository).findPorUuidClientePaginado(
                eq(UUID_CLIENTE), eq(PageRequest.of(0, 5)));
    }

    @Test
    @DisplayName("Tras cerrar sesión el dispositivo deja de ver el historial de la cuenta")
    void ultimosPedidos_trasLogout_noUsaElHistorialDeLaCuenta() {
        // Regresión del bug de logout: el dispositivo había iniciado sesión, así que sus
        // pedidos quedaron con id_usuario_web. Antes eso bastaba para seguir entrando al
        // historial combinado para siempre; ahora manda la sesión, que el logout cerró.
        dispositivoInvitado();
        when(pedidoRepository.findPorUuidClientePaginado(anyString(), any()))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PageRequest.of(0, 50));

        verify(pedidoRepository, never())
                .findPorUuidClienteOIdUsuarioWeb(anyString(), any(), any());
        verify(pedidoRepository).findPorUuidClientePaginado(
                eq(UUID_CLIENTE), eq(PageRequest.of(0, 5)));
    }

    @Test
    @DisplayName("Dispositivo desconocido: se trata como invitado, no revienta")
    void ultimosPedidos_dispositivoDesconocido_esInvitado() {
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE)).thenReturn(Optional.empty());
        when(pedidoRepository.findPorUuidClientePaginado(anyString(), any()))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        verify(pedidoRepository).findPorUuidClientePaginado(
                eq(UUID_CLIENTE), eq(PageRequest.of(0, 5)));
    }

    // ── rutas: tiempo estimado de reparto (CARD-94) ──────────────────────────

    @Test
    @DisplayName("rutas - expone tiempoEstimadoMin desde la OrdenRuta de la zona")
    void rutas_exponeTiempoEstimadoMin() {
        // Regresion: el dato ya vivia en orden_ruta y el front ya lo tenia tipado,
        // pero el DTO no lo copiaba, asi que el carrito caia en un estimado local
        // calculado por hora del dia, igual para todas las zonas.
        Ruta ruta = Ruta.builder()
                .idRuta(1)
                .uuidRuta("uuid-ruta-1")
                .nombre("Centro")
                .isActive(true)
                .ordenRuta(OrdenRuta.builder().idOrdenRuta(7).tiempoEstimadoMin(35).build())
                .build();
        when(rutaRepository.findAll()).thenReturn(List.of(ruta));

        List<RutaWebResponseDTO> resultado = service.rutas();

        assertEquals(1, resultado.size());
        assertEquals(35, resultado.get(0).getTiempoEstimadoMin(),
                "el tiempo de la OrdenRuta debe llegar al cliente");
    }

    @Test
    @DisplayName("rutas - zona sin grupo de reparto deja tiempoEstimadoMin en null, no rompe")
    void rutas_sinOrdenRuta_tiempoEstimadoNull() {
        // Una zona activa puede no tener grupo asignado todavia: el null-check tiene
        // que cubrirla igual que ya cubre las dos horas de la ventana.
        Ruta ruta = Ruta.builder()
                .idRuta(2).uuidRuta("uuid-ruta-2").nombre("Sin grupo").isActive(true)
                .ordenRuta(null)
                .build();
        when(rutaRepository.findAll()).thenReturn(List.of(ruta));

        List<RutaWebResponseDTO> resultado = service.rutas();

        assertNull(resultado.get(0).getTiempoEstimadoMin());
        assertNull(resultado.get(0).getIdOrdenRuta());
    }
}
