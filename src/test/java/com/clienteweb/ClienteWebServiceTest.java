package com.clienteweb;

import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.ClienteCuentaWeb;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.CorreoService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.domain.service.web.ClienteWebService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.ResetPasswordWebRequestDTO;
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

    // ── ultimosPedidos: routing invitado vs cuenta ───────────────────────────

    @Test
    @DisplayName("Invitado: lookup vacío → usa findPorUuidClientePaginado (solo dispositivo)")
    void ultimosPedidos_invitado_usaQueryDeDispositivo() {
        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(Collections.emptyList());
        when(pedidoRepository.findPorUuidClientePaginado(UUID_CLIENTE, PAGEABLE))
                .thenReturn(paginaVacia());

        service.ultimosPedidos(UUID_CLIENTE, PAGEABLE);

        verify(pedidoRepository).findPorUuidClientePaginado(UUID_CLIENTE, PAGEABLE);
        verify(pedidoRepository, never())
                .findPorUuidClienteOIdUsuarioWeb(anyString(), any(), any());
    }

    @Test
    @DisplayName("Con cuenta: lookup devuelve idUsuarioWeb → usa findPorUuidClienteOIdUsuarioWeb")
    void ultimosPedidos_conCuenta_usaQueryCombinada() {
        when(pedidoRepository.findIdUsuarioWebByUuidCliente(eq(UUID_CLIENTE), any()))
                .thenReturn(List.of(ID_USUARIO_WEB));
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

        verify(pedidoRepository).findIdUsuarioWebByUuidCliente(
                eq(UUID_CLIENTE), eq(PageRequest.of(0, 1)));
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
