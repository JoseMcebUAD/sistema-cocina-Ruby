package com.altademanda;

import com.cocinarubi.dao.AltaDemandaRepository;
import com.cocinarubi.domain.entity.AltaDemanda;
import com.cocinarubi.domain.service.AltaDemandaService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.AltaDemandaResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios para {@link AltaDemandaService}.
 * Capa: Service — sin Spring context ni base de datos.
 */
@ExtendWith(MockitoExtension.class)
public class AltaDemandaServiceTest {

    @Mock private AltaDemandaRepository altaDemandaRepository;

    @InjectMocks
    private AltaDemandaService altaDemandaService;

    private static final int SINGLETON_ID = 1;

    private AltaDemanda singleton(boolean activo) {
        return AltaDemanda.builder()
                .idAltaDemanda(SINGLETON_ID)
                .activo(activo)
                .build();
    }

    // ── getEstado ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("getEstado - singleton activo devuelve true")
    public void getEstado_cuandoActivo_devuelveTrue() {
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.of(singleton(true)));

        assertTrue(altaDemandaService.getEstado());
    }

    @Test
    @DisplayName("getEstado - singleton inactivo devuelve false")
    public void getEstado_cuandoInactivo_devuelveFalse() {
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.of(singleton(false)));

        assertFalse(altaDemandaService.getEstado());
    }

    @Test
    @DisplayName("getEstado - singleton no inicializado devuelve false (fail-open: pedidos no se bloquean por error de infra)")
    public void getEstado_cuandoSingletonNoExiste_devuelveFalse() {
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.empty());

        assertFalse(altaDemandaService.getEstado());
    }

    // ── setEstado ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("setEstado(true) - persiste activo=true y devuelve true")
    public void setEstado_activa_persisteYDevuelveTrue() {
        AltaDemanda singleton = singleton(false);
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.of(singleton));
        when(altaDemandaRepository.save(any(AltaDemanda.class))).thenAnswer(inv -> inv.getArgument(0));

        AltaDemandaResponseDTO resultado = altaDemandaService.setEstado(true);

        assertTrue(resultado.isActivo());
        verify(altaDemandaRepository).save(any(AltaDemanda.class));
    }

    @Test
    @DisplayName("setEstado(false) - persiste activo=false y devuelve false")
    public void setEstado_desactiva_persisteYDevuelveFalse() {
        AltaDemanda singleton = singleton(true);
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.of(singleton));
        when(altaDemandaRepository.save(any(AltaDemanda.class))).thenAnswer(inv -> inv.getArgument(0));

        AltaDemandaResponseDTO resultado = altaDemandaService.setEstado(false);

        assertFalse(resultado.isActivo());
        verify(altaDemandaRepository).save(any(AltaDemanda.class));
    }

    @Test
    @DisplayName("setEstado - singleton no inicializado lanza BusinessException 500")
    public void setEstado_cuandoSingletonNoExiste_lanza500() {
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.empty());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> altaDemandaService.setEstado(true));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, ex.getHttpStatus());
    }

    @Test
    @DisplayName("setEstado(true) dos veces seguidas es idempotente: ambas devuelven true")
    public void setEstado_activaDosVeces_devuelveTrueAmbas() {
        AltaDemanda singleton = singleton(true);
        when(altaDemandaRepository.findById(SINGLETON_ID)).thenReturn(Optional.of(singleton));
        when(altaDemandaRepository.save(any(AltaDemanda.class))).thenAnswer(inv -> inv.getArgument(0));

        AltaDemandaResponseDTO primera = altaDemandaService.setEstado(true);
        AltaDemandaResponseDTO segunda = altaDemandaService.setEstado(true);

        assertTrue(primera.isActivo());
        assertTrue(segunda.isActivo());
    }
}
