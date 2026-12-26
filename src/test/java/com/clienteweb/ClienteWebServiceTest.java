package com.clienteweb;

import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.ClienteWebService;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    // ── ultimosPedidos: routing invitado vs cuenta ───────────────────────────

    @Test
    @DisplayName("Invitado: lookup vacío → usa findPorUuidClientePaginado (solo dispositivo)")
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
    @DisplayName("Con cuenta: lookup devuelve idUsuarioWeb → usa findPorUuidClienteOIdUsuarioWeb")
    void ultimosPedidos_conCuenta_usaQueryCombinada() {
        // El dispositivo tiene un pedido asociado a la cuenta
        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(List.of(ID_USUARIO_WEB));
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

        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(List.of(ID_USUARIO_WEB));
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
    @DisplayName("ultimosPedidos: el lookup limita a 1 fila (PageRequest.of(0, 1))")
    void ultimosPedidos_lookup_limitaAUnaFila() {
        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(Collections.emptyList());
        when(pedidoRepository.findPorUuidClientePaginado(anyString(), any()))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        // El Pageable del lookup debe pedir exactamente 1 fila en la página 0
        verify(pedidoRepository).findIdUsuarioWebByUuidCliente(
                eq(UUID_CLIENTE), eq(PageRequest.of(0, 1)));
    }
}
