package com.paquete;

import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.CategoriaProducto;
import com.cocinarubi.dao.ComidaRepository;
import com.cocinarubi.dao.ComplementoRepository;
import com.cocinarubi.dao.DesayunoRepository;
import com.cocinarubi.dao.PaqueteTemplateRepository;
import com.cocinarubi.dao.ProductoCocinaRepository;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.PaqueteTemplateLineaRequestDTO;
import com.cocinarubi.presentation.dto.request.PaqueteTemplateRequestDTO;
import com.cocinarubi.presentation.dto.response.PaqueteTemplateResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PaqueteTemplateServiceTest {

    @Mock private PaqueteTemplateRepository paqueteTemplateRepository;
    @Mock private ComidaRepository comidaRepository;
    @Mock private DesayunoRepository desayunoRepository;
    @Mock private ComplementoRepository complementoRepository;
    @Mock private ProductoCocinaRepository productoCocinaRepository;

    @InjectMocks
    private PaqueteTemplateService paqueteTemplateService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private PaqueteTemplateRequestDTO dtoValido() {
        PaqueteTemplateRequestDTO dto = new PaqueteTemplateRequestDTO();
        dto.setNombre("Paquete semanal familiar");
        dto.setDescripcion("5 comidas de lunes a viernes");
        dto.setPrecio(new BigDecimal("500.00"));
        dto.setDuracionSemanas(1);
        dto.setDiasHabilitados("LUN,MAR,MIE,JUE,VIE");
        dto.setComidasPorDia(1);
        dto.setEstatus(Estatus.DISPONIBLE);
        dto.setComidas(List.of(new PaqueteTemplateLineaRequestDTO(CategoriaProducto.COMIDA, 1, 1)));
        return dto;
    }

    private PaqueteTemplate preparedConId(int id) {
        return PaqueteTemplate.builder()
                .idPaqueteTemplate(id)
                .nombre("Paquete semanal familiar")
                .precio(new BigDecimal("500.00"))
                .duracionSemanas(1)
                .diasHabilitados("LUN,MAR,MIE,JUE,VIE")
                .comidasPorDia(1)
                .estatus(Estatus.DISPONIBLE)
                .comidas(new java.util.ArrayList<>())
                .build();
    }

    private Comida comidaExistente(int id) {
        Comida c = new Comida();
        c.setIdComida(id);
        c.setNombreComida("Comida demo");
        return c;
    }

    // ── Normalización de días (CA1: días habilitados) ─────────────────────────

    @Test
    @DisplayName("save - normaliza CSV de días a mayúsculas y orden enum")
    public void save_normalizaDias() {
        PaqueteTemplateRequestDTO dto = dtoValido();
        dto.setDiasHabilitados(" vie, mie , lun");  // lowercase, desordenado, con espacios
        when(comidaRepository.findAllById(anyIterable())).thenReturn(List.of(comidaExistente(1)));
        when(paqueteTemplateRepository.save(any())).thenAnswer(inv -> {
            PaqueteTemplate pt = inv.getArgument(0);
            pt.setIdPaqueteTemplate(100);
            // simula el auto-increment de JPA en las líneas hijas
            int[] seq = {1};
            pt.getComidas().forEach(c -> c.setIdPaqueteTemplateComida(seq[0]++));
            return pt;
        });

        PaqueteTemplateResponseDTO result = paqueteTemplateService.save(dto);

        assertEquals("LUN,MIE,VIE", result.getDiasHabilitados());
        System.out.println("[OK] save normalizó 'vie, mie , lun' → " + result.getDiasHabilitados());
    }

    @Test
    @DisplayName("save - rechaza día inválido en el CSV")
    public void save_diaInvalido() {
        PaqueteTemplateRequestDTO dto = dtoValido();
        dto.setDiasHabilitados("LUN,XYZ,MAR");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> paqueteTemplateService.save(dto));
        assertTrue(ex.getMessage().contains("XYZ"), "El mensaje debe citar el token inválido");
        verify(paqueteTemplateRepository, never()).save(any());
        System.out.println("[OK] save rechazó 'XYZ' como día inválido");
    }

    @Test
    @DisplayName("save - rechaza CSV sin días útiles")
    public void save_diasVacios() {
        PaqueteTemplateRequestDTO dto = dtoValido();
        dto.setDiasHabilitados(" , , ");

        assertThrows(BusinessException.class, () -> paqueteTemplateService.save(dto));
        verify(paqueteTemplateRepository, never()).save(any());
        System.out.println("[OK] save rechazó CSV sin días útiles");
    }

    // ── Validación de líneas polimórficas ─────────────────────────────────────

    @Test
    @DisplayName("save - rechaza líneas que referencian comidas inexistentes")
    public void save_comidaInexistente() {
        PaqueteTemplateRequestDTO dto = dtoValido();
        dto.setComidas(List.of(new PaqueteTemplateLineaRequestDTO(CategoriaProducto.COMIDA, 999, 1)));
        when(comidaRepository.findAllById(anyIterable())).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> paqueteTemplateService.save(dto));
        assertTrue(ex.getMessage().contains("999"));
        verify(paqueteTemplateRepository, never()).save(any());
        System.out.println("[OK] save rechazó COMIDA #999 inexistente");
    }

    // ── findById / delete ─────────────────────────────────────────────────────

    @Test
    @DisplayName("findById - lanza BusinessException cuando no existe")
    public void findById_noEncontrado() {
        when(paqueteTemplateRepository.findByIdWithComidas(99)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> paqueteTemplateService.findById(99));
        System.out.println("[OK] findById lanzó BusinessException para id=99");
    }

    @Test
    @DisplayName("findById - retorna el paquete cuando existe")
    public void findById_encontrado() {
        when(paqueteTemplateRepository.findByIdWithComidas(10)).thenReturn(Optional.of(preparedConId(10)));

        PaqueteTemplateResponseDTO result = paqueteTemplateService.findById(10);

        assertNotNull(result);
        assertEquals(10, result.getIdPaqueteTemplate());
        assertEquals("LUN,MAR,MIE,JUE,VIE", result.getDiasHabilitados());
        System.out.println("[OK] findById retornó paquete id=10");
    }

    @Test
    @DisplayName("delete - elimina cuando existe")
    public void delete_exitoso() {
        when(paqueteTemplateRepository.existsById(10)).thenReturn(true);

        assertDoesNotThrow(() -> paqueteTemplateService.delete(10));
        verify(paqueteTemplateRepository).deleteById(10);
        System.out.println("[OK] delete eliminó paquete id=10");
    }

    @Test
    @DisplayName("delete - lanza BusinessException cuando no existe")
    public void delete_noEncontrado() {
        when(paqueteTemplateRepository.existsById(99)).thenReturn(false);

        assertThrows(BusinessException.class, () -> paqueteTemplateService.delete(99));
        verify(paqueteTemplateRepository, never()).deleteById(anyInt());
        System.out.println("[OK] delete lanzó BusinessException para id=99");
    }
}
