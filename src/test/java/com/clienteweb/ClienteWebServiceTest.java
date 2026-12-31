package com.clienteweb;

import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.ClienteCuentaWeb;
import com.cocinarubi.domain.entity.OrdenRuta;
import com.cocinarubi.domain.entity.Ruta;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.CorreoService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.ClienteWebService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.ResetPasswordWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import com.cocinarubi.util.HashUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para {@link ClienteWebService}.
 * Cubre: routing de ultimosPedidos, teléfono en login (CA6), reset de contraseña (CA5).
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
    @Mock private CorreoService correoService;

    private ClienteWebService service;

    private static final String UUID_CLIENTE    = "uuid-dispositivo-test";
    private static final Integer ID_USUARIO_WEB = 99;
    private static final Pageable PAGEABLE      = PageRequest.of(0, 10);
    private static final String FRONTEND_BASE   = "http://localhost:5173";

    @BeforeEach
    void setUp() {
        service = new ClienteWebService(
                clienteRepository, rutaRepository, rutaService,
                pedidoRepository, pedidoMapper, eventPublisher,
                cuentaClienteWebRepository, passwordEncoder,
                correoService, FRONTEND_BASE);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Page<com.cocinarubi.domain.entity.Pedido> paginaConUno() {
        return new PageImpl<>(List.of(new com.cocinarubi.domain.entity.Pedido()), PAGEABLE, 1);
    }

    private Page<com.cocinarubi.domain.entity.Pedido> paginaVacia() {
        return new PageImpl<>(Collections.emptyList(), PAGEABLE, 0);
    }

    private ClienteCuentaWeb cuentaSinTelefono() {
        return ClienteCuentaWeb.builder()
                .idCuentaClienteWeb(1)
                .correo("test@test.com")
                .passwordHash("hash")
                .activo(true)
                .fechaCreacion(LocalDateTime.now())
                .build();
    }

    private Cliente clienteExistente() {
        return Cliente.builder()
                .uuidCliente(UUID_CLIENTE)
                .sessionTokenHash("old-hash")
                .tokenExpiracion(LocalDateTime.now().plusDays(7))
                .build();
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
        dispositivoInvitado();
        // El servicio aplica cap a MAX_SIZE_ANONIMO=5; PAGEABLE tiene size 10 → llega size 5
        Pageable pageableAnonimo = PageRequest.of(0, 5);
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

        verify(pedidoRepository)
                .findPorUuidClienteOIdUsuarioWeb(UUID_CLIENTE, ID_USUARIO_WEB, PAGEABLE);
        verify(pedidoRepository, never())
                .findPorUuidClientePaginado(anyString(), any());
    }

    @Test
    @DisplayName("Con cuenta: el Page resultante incluye pedidos de otros dispositivos")
    void ultimosPedidos_conCuenta_incluyePedidosDeOtroDispositivo() {
        com.cocinarubi.domain.entity.Pedido pedidoDeOtroDispositivo = new com.cocinarubi.domain.entity.Pedido();
        Page<com.cocinarubi.domain.entity.Pedido> paginaCombinada = new PageImpl<>(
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

    // ── CA6: Teléfono en login ────────────────────────────────────────────────

    @Test
    @DisplayName("CA6: login con teléfono nuevo guarda el teléfono en la cuenta")
    void login_conTelefonoNuevo_guardaTelefono() {
        ClienteCuentaWeb cuenta = cuentaSinTelefono();
        LoginWebRequestDTO dto = new LoginWebRequestDTO();
        dto.setCorreo("test@test.com");
        dto.setPassword("pass");
        dto.setTelefono("9611234567");

        when(cuentaClienteWebRepository.findByCorreo("test@test.com"))
                .thenReturn(Optional.of(cuenta));
        when(passwordEncoder.matches("pass", "hash")).thenReturn(true);
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE))
                .thenReturn(Optional.of(clienteExistente()));
        when(clienteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.login(dto, UUID_CLIENTE);

        // La cuenta debe haberse guardado con el teléfono nuevo
        ArgumentCaptor<ClienteCuentaWeb> captor = ArgumentCaptor.forClass(ClienteCuentaWeb.class);
        verify(cuentaClienteWebRepository).save(captor.capture());
        assertEquals("9611234567", captor.getValue().getTelefono(),
                "El teléfono nuevo debe persistirse en la cuenta");
    }

    @Test
    @DisplayName("CA6: login sin teléfono en la request no llama save en la cuenta")
    void login_sinTelefono_noGuardaNada() {
        ClienteCuentaWeb cuenta = cuentaSinTelefono();
        LoginWebRequestDTO dto = new LoginWebRequestDTO();
        dto.setCorreo("test@test.com");
        dto.setPassword("pass");
        // sin setTelefono

        when(cuentaClienteWebRepository.findByCorreo("test@test.com"))
                .thenReturn(Optional.of(cuenta));
        when(passwordEncoder.matches("pass", "hash")).thenReturn(true);
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE))
                .thenReturn(Optional.of(clienteExistente()));
        when(clienteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.login(dto, UUID_CLIENTE);

        // Sin teléfono en la request, no debe tocarse la cuenta
        verify(cuentaClienteWebRepository, never()).save(any());
    }

    @Test
    @DisplayName("CA6: login no reemplaza el teléfono existente aunque el body traiga otro")
    void login_noReemplazaTelefonoExistente() {
        ClienteCuentaWeb cuentaConTelefono = cuentaSinTelefono();
        cuentaConTelefono.setTelefono("9611111111");

        LoginWebRequestDTO dto = new LoginWebRequestDTO();
        dto.setCorreo("test@test.com");
        dto.setPassword("pass");
        dto.setTelefono("9619999999");   // teléfono distinto en el body

        when(cuentaClienteWebRepository.findByCorreo("test@test.com"))
                .thenReturn(Optional.of(cuentaConTelefono));
        when(passwordEncoder.matches("pass", "hash")).thenReturn(true);
        when(clienteRepository.findByUuidCliente(UUID_CLIENTE))
                .thenReturn(Optional.of(clienteExistente()));
        when(clienteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.login(dto, UUID_CLIENTE);

        // La cuenta ya tiene teléfono; no debe pisarse con el del body
        verify(cuentaClienteWebRepository, never()).save(any());
        assertEquals("9611111111", cuentaConTelefono.getTelefono(),
                "El teléfono original no debe modificarse");
    }

    // ── CA5: Reset de contraseña ──────────────────────────────────────────────

    @Test
    @DisplayName("CA5: token válido → guarda nueva contraseña e invalida el token")
    void resetPassword_tokenValido_cambiaPasswordEInvalidaToken() {
        String tokenPlano = "token-plano-valido";
        String hash = HashUtils.sha256Hex(tokenPlano);

        ClienteCuentaWeb cuenta = cuentaSinTelefono();
        cuenta.setResetTokenHash(hash);
        cuenta.setResetTokenExpiracion(LocalDateTime.now().plusMinutes(30));

        when(cuentaClienteWebRepository.findByResetTokenHash(hash))
                .thenReturn(Optional.of(cuenta));
        when(passwordEncoder.encode("NuevaPass123!")).thenReturn("nuevo-hash-bcrypt");

        ResetPasswordWebRequestDTO dto = new ResetPasswordWebRequestDTO();
        dto.setToken(tokenPlano);
        dto.setNuevaPassword("NuevaPass123!");

        service.resetearPassword(dto);

        // Debe haber hasheado la nueva contraseña
        verify(passwordEncoder).encode("NuevaPass123!");

        // El token debe haberse borrado en la cuenta guardada
        ArgumentCaptor<ClienteCuentaWeb> captor = ArgumentCaptor.forClass(ClienteCuentaWeb.class);
        verify(cuentaClienteWebRepository).save(captor.capture());
        assertNull(captor.getValue().getResetTokenHash(), "El hash del token debe quedar null tras el reset");
        assertNull(captor.getValue().getResetTokenExpiracion(), "La expiración debe quedar null tras el reset");
        assertEquals("nuevo-hash-bcrypt", captor.getValue().getPasswordHash(),
                "La contraseña debe haberse actualizado con BCrypt");
    }

    @Test
    @DisplayName("CA5: token inexistente → BusinessException 400")
    void resetPassword_tokenInexistente_lanza400() {
        when(cuentaClienteWebRepository.findByResetTokenHash(anyString()))
                .thenReturn(Optional.empty());

        ResetPasswordWebRequestDTO dto = new ResetPasswordWebRequestDTO();
        dto.setToken("token-que-no-existe");
        dto.setNuevaPassword("NuevaPass123!");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resetearPassword(dto));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus(),
                "Un token inexistente debe lanzar 400, no 422 ni 500");
    }

    @Test
    @DisplayName("CA5: token expirado → BusinessException 422")
    void resetPassword_tokenExpirado_lanza422() {
        String tokenPlano = "token-expirado";
        String hash = HashUtils.sha256Hex(tokenPlano);

        ClienteCuentaWeb cuenta = cuentaSinTelefono();
        cuenta.setResetTokenHash(hash);
        cuenta.setResetTokenExpiracion(LocalDateTime.now().minusHours(2));  // ya venció

        when(cuentaClienteWebRepository.findByResetTokenHash(hash))
                .thenReturn(Optional.of(cuenta));

        ResetPasswordWebRequestDTO dto = new ResetPasswordWebRequestDTO();
        dto.setToken(tokenPlano);
        dto.setNuevaPassword("NuevaPass123!");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.resetearPassword(dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus(),
                "Un token expirado debe lanzar 422, no 400");
    }

    @Test
    @DisplayName("CA5: SMTP caído → solicitarRecuperacion completa sin lanzar excepción (promesa de siempre 200)")
    void solicitarRecuperacion_smtpCaido_noLanzaExcepcion() {
        ClienteCuentaWeb cuenta = cuentaSinTelefono();
        when(cuentaClienteWebRepository.findByCorreo("test@test.com"))
                .thenReturn(Optional.of(cuenta));
        when(cuentaClienteWebRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new RuntimeException("SMTP connection refused"))
                .when(correoService).enviarResetPassword(anyString(), anyString());

        // El método no debe propagar la excepción: CA5 promete responder siempre 200
        assertDoesNotThrow(() -> service.solicitarRecuperacion("test@test.com"),
                "Un fallo de SMTP no debe propagarse como excepción al controlador");

        // El token debe haberse guardado aunque el correo haya fallado
        verify(cuentaClienteWebRepository).save(any());
    }
}
