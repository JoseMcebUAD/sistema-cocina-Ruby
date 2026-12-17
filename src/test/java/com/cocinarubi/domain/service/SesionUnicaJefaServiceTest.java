package com.cocinarubi.domain.service;

import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios de SesionUnicaJefaService con Redis y denylist mockeados.
 * Capa: Service — sin contexto Spring, sin Redis real.
 *
 * <p>Cubren las tres reglas de la HU de sesion unica JEFA: que exista una sola
 * sesion (regla 1), que forzar no desaloje a otra persona (regla 3) y que la
 * sesion vigente solo se suelte con logout explicito.</p>
 */
@ExtendWith(MockitoExtension.class)
class SesionUnicaJefaServiceTest {

    @Mock private StringRedisTemplate redis;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private JwtDenylistService denylist;

    @InjectMocks private SesionUnicaJefaService service;

    private static final String CLAVE = SesionUnicaJefaService.CLAVE_SESION;
    private static final String USERNAME = "rubi";
    private static final String OTRA_JEFA = "otra_jefa";
    private static final String JTI_NUEVO = "jti-nuevo";
    private static final String JTI_VIEJO = "jti-viejo";

    @BeforeEach
    void setUp() {
        // lenient: el caso de un rol que no es JEFA sale antes de tocar Redis, y con
        // el stub estricto Mockito lo marcaba como UnnecessaryStubbing.
        lenient().when(redis.opsForValue()).thenReturn(valueOps);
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

    /** Valor de sesion tal como lo escribe el servicio, con token asociado. */
    private String sesionDe(String username, String jti, Instant expiracion) {
        return username + "|" + jti + "|" + expiracion.getEpochSecond();
    }

    private Instant enUnaHora() {
        return Instant.now().plus(Duration.ofHours(1));
    }

    // ── Sin sesion previa ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("JEFA primera vez: registra la sesion, sin delete ni revocacion")
    void jefa_primeraVez_registra() {
        when(valueOps.get(CLAVE)).thenReturn(null);
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() -> service.validarYRegistrar(jefa(USERNAME)));

        verify(redis, never()).delete(CLAVE);
        verifyNoInteractions(denylist);
    }

    @Test
    @DisplayName("El valor guardado lleva username, jti y expiracion del token emitido")
    void jefa_registra_guardaJtiYExpiracion() {
        Instant expiracion = enUnaHora();
        when(valueOps.get(CLAVE)).thenReturn(null);
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        service.validarYRegistrar(jefa(USERNAME), false, JTI_NUEVO, expiracion);

        ArgumentCaptor<String> valor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).setIfAbsent(eq(CLAVE), valor.capture(), any(Duration.class));
        assertEquals(sesionDe(USERNAME, JTI_NUEVO, expiracion), valor.getValue());
    }

    @Test
    @DisplayName("Sin datos del token guarda solo el username")
    void jefa_registra_sinToken_guardaSoloUsername() {
        when(valueOps.get(CLAVE)).thenReturn(null);
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        service.validarYRegistrar(jefa(USERNAME), false, null, null);

        verify(valueOps).setIfAbsent(eq(CLAVE), eq(USERNAME), any(Duration.class));
    }

    @Test
    @DisplayName("COCINA siempre pasa: sin interaccion con Redis ni con la denylist")
    void cocina_ignorada() {
        assertDoesNotThrow(() -> service.validarYRegistrar(cocina("ana")));
        verifyNoInteractions(valueOps);
        verifyNoInteractions(denylist);
    }

    // ── Con sesion activa, sin forzar ─────────────────────────────────────────────

    @Test
    @DisplayName("Sesion activa sin forzar: 409 SESION_JEFA_ACTIVA y no toca nada")
    void jefa_conSesionActiva_sinForzar_lanzaExcepcion() {
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(USERNAME, JTI_VIEJO, enUnaHora()));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validarYRegistrar(jefa(USERNAME)));

        assertEquals(ErrorCode.SESION_JEFA_ACTIVA, ex.getTipoErrorCode());
        verify(redis, never()).delete(CLAVE);
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        verifyNoInteractions(denylist);
    }

    // ── Forzar: regla 3 — no se desaloja a otra JEFA ──────────────────────────────

    @Test
    @DisplayName("Forzar con la sesion de OTRA jefa: 409 y la sesion ajena sobrevive")
    void jefa_forzar_sesionDeOtraJefa_rechaza() {
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(OTRA_JEFA, JTI_VIEJO, enUnaHora()));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validarYRegistrar(jefa(USERNAME), true, JTI_NUEVO, enUnaHora()));

        assertEquals(ErrorCode.SESION_JEFA_ACTIVA, ex.getTipoErrorCode());
        // Lo que la card declara fuera de alcance: cerrar la sesion de otra persona
        verify(redis, never()).delete(CLAVE);
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        verify(denylist, never()).revocar(anyString(), anyLong());
    }

    // ── Forzar: regla 1 — el token desalojado se revoca ───────────────────────────

    @Test
    @DisplayName("Forzar la propia sesion: revoca el token viejo, libera y registra")
    void jefa_forzar_propiaSesion_revocaYRegistra() {
        Instant expiracionVieja = enUnaHora();
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(USERNAME, JTI_VIEJO, expiracionVieja));
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() ->
                service.validarYRegistrar(jefa(USERNAME), true, JTI_NUEVO, enUnaHora()));

        // El orden importa: primero se revoca y libera, despues se registra la nueva
        var orden = inOrder(denylist, redis, valueOps);
        orden.verify(denylist).revocar(eq(JTI_VIEJO), anyLong());
        orden.verify(redis).delete(CLAVE);
        orden.verify(valueOps).setIfAbsent(eq(CLAVE), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("La TTL de la revocacion es lo que le quedaba de vida al token viejo")
    void jefa_forzar_revocaConTtlRestante() {
        Instant expiracionVieja = Instant.now().plus(Duration.ofHours(3));
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(USERNAME, JTI_VIEJO, expiracionVieja));
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        service.validarYRegistrar(jefa(USERNAME), true, JTI_NUEVO, enUnaHora());

        ArgumentCaptor<Long> ttl = ArgumentCaptor.forClass(Long.class);
        verify(denylist).revocar(eq(JTI_VIEJO), ttl.capture());
        // ~3 h; margen amplio para no depender del reloj dentro del test
        assertTrue(ttl.getValue() > Duration.ofHours(2).getSeconds(),
                "la TTL deberia acercarse a las 3 h restantes, fue " + ttl.getValue());
        assertTrue(ttl.getValue() <= Duration.ofHours(3).getSeconds());
    }

    @Test
    @DisplayName("Clave vieja sin jti: no hay token que revocar, pero la sesion se retoma")
    void jefa_forzar_claveSinJti_registraIgual() {
        // Formato que escribia la version anterior del servicio: username suelto
        when(valueOps.get(CLAVE)).thenReturn(USERNAME);
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(true);

        assertDoesNotThrow(() ->
                service.validarYRegistrar(jefa(USERNAME), true, JTI_NUEVO, enUnaHora()));

        verify(denylist, never()).revocar(anyString(), anyLong());
        verify(redis).delete(CLAVE);
    }

    @Test
    @DisplayName("Carrera: si otra JEFA se registra entre el delete y el SET NX, 409")
    void jefa_forzar_carreraPerdida_lanzaExcepcion() {
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(USERNAME, JTI_VIEJO, enUnaHora()));
        when(valueOps.setIfAbsent(eq(CLAVE), anyString(), any(Duration.class))).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.validarYRegistrar(jefa(USERNAME), true, JTI_NUEVO, enUnaHora()));

        assertEquals(ErrorCode.SESION_JEFA_ACTIVA, ex.getTipoErrorCode());
    }

    // ── liberar ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("liberar: borra la clave si el titular coincide, aunque lleve jti")
    void liberar_titularCorrecto_borra() {
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(USERNAME, JTI_VIEJO, enUnaHora()));

        service.liberar(USERNAME);

        verify(redis).delete(CLAVE);
    }

    @Test
    @DisplayName("liberar: no borra si el titular es otro usuario")
    void liberar_titularDistinto_noBorra() {
        when(valueOps.get(CLAVE)).thenReturn(sesionDe(OTRA_JEFA, JTI_VIEJO, enUnaHora()));

        service.liberar(USERNAME);

        verify(redis, never()).delete(CLAVE);
    }

    @Test
    @DisplayName("liberar: sin sesion registrada no hace nada")
    void liberar_sinSesion_noBorra() {
        when(valueOps.get(CLAVE)).thenReturn(null);

        service.liberar(USERNAME);

        verify(redis, never()).delete(CLAVE);
    }
}
