package com.cocinarubi.domain.service;

import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios de SesionUnicaJefaService con Redis mockeado.
 * Capa: Service — sin contexto Spring, sin Redis real.
 */
@ExtendWith(MockitoExtension.class)
class SesionUnicaJefaServiceTest {

    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;

    @InjectMocks private SesionUnicaJefaService service;

    private static final String CLAVE = SesionUnicaJefaService.CLAVE_SESION;
    private static final String USERNAME = "rubi";

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private UserDetails jefa(String username) {
        GrantedAuthority rol = () -> "ROLE_JEFA_COCINA";
        return new User(username, "x", List.of(rol));
    }

    private UserDetails cocina(String username) {
        GrantedAuthority rol = () -> "ROLE_COCINA";
        return new User(username, "x", List.of(rol));
    }

    // ── validarYRegistrar (sin forzar) ────────────────────────────────────────────

    @Test
    @DisplayName("JEFA primera vez: registra sesion sin excepcion ni delete")
    void jefa_primeraVez_registra() {
        when(valueOps.setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> service.validarYRegistrar(jefa(USERNAME)));

        verify(valueOps).setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class));
        verify(redis, never()).delete(CLAVE);
    }

    @Test
    @DisplayName("JEFA con sesion activa sin forzar: lanza BusinessException SESION_JEFA_ACTIVA")
    void jefa_conSesionActiva_sinForzar_lanzaExcepcion() {
        when(valueOps.setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class))).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validarYRegistrar(jefa(USERNAME)));

        assertEquals(ErrorCode.SESION_JEFA_ACTIVA, ex.getTipoErrorCode());
        // No debe borrar la clave si no se fuerza
        verify(redis, never()).delete(CLAVE);
    }

    @Test
    @DisplayName("COCINA siempre pasa: sin interaccion con Redis")
    void cocina_ignorada() {
        assertDoesNotThrow(() -> service.validarYRegistrar(cocina("ana")));
        verifyNoInteractions(valueOps);
    }

    // ── validarYRegistrar con forzar=true ─────────────────────────────────────────

    @Test
    @DisplayName("forzar=true: delete incondicional antes de SET NX, sin excepcion")
    void jefa_conForzar_borraPrimero() {
        // Tras el delete, SET NX tiene exito
        when(valueOps.setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> service.validarYRegistrar(jefa(USERNAME), true));

        // delete debe ocurrir ANTES del setIfAbsent
        var orden = inOrder(redis, valueOps);
        orden.verify(redis).delete(CLAVE);
        orden.verify(valueOps).setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class));
    }

    @Test
    @DisplayName("forzar=true sin sesion previa: delete es no-op pero igual se llama")
    void jefa_sinSesionPrevia_conForzar_registra() {
        when(valueOps.setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> service.validarYRegistrar(jefa(USERNAME), true));

        verify(redis).delete(CLAVE);
        verify(valueOps).setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class));
    }

    @Test
    @DisplayName("forzar=false delega igual que el overload sin parametro")
    void forzarFalse_mismoBehaviorQueOverloadSinParam() {
        when(valueOps.setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> service.validarYRegistrar(jefa(USERNAME), false));

        verify(redis, never()).delete(CLAVE);
    }

    // ── liberar ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("liberar: borra la clave si el titular coincide")
    void liberar_titularCorrecto_borra() {
        when(valueOps.get(CLAVE)).thenReturn(USERNAME);

        service.liberar(USERNAME);

        verify(redis).delete(CLAVE);
    }

    @Test
    @DisplayName("liberar: no borra si el titular es otro usuario")
    void liberar_titularDistinto_noBorra() {
        when(valueOps.get(CLAVE)).thenReturn("otra_jefa");

        service.liberar(USERNAME);

        verify(redis, never()).delete(CLAVE);
    }
}
