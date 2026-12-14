package com.cocinarubi.domain.service;

import com.cocinarubi.dao.FondoCajaRepository;
import com.cocinarubi.dao.FondoCajaSemillaRepository;
import com.cocinarubi.domain.entity.FondoCaja;
import com.cocinarubi.domain.entity.FondoCajaSemilla;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.FondoCajaRequestDTO;
import com.cocinarubi.presentation.dto.request.FondoCajaSemillaRequestDTO;
import com.cocinarubi.presentation.dto.response.FondoCajaResponseDTO;
import com.cocinarubi.presentation.dto.response.FondoCajaSemillaResponseDTO;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Lógica de negocio del fondo inicial de caja.
 * Capa: Service — un registro por día (upsert), semilla configurable como sugerencia de prellenado.
 */
@Service
public class FondoCajaService {

    private static final int ID_SEMILLA = 1;
    // America/Merida: misma zona que CorteCajaImpresionService para coherencia del "día actual"
    private static final ZoneId ZONA = ZoneId.of("America/Merida");

    private final FondoCajaRepository fondoCajaRepository;
    private final FondoCajaSemillaRepository semillaRepository;

    public FondoCajaService(FondoCajaRepository fondoCajaRepository,
                            FondoCajaSemillaRepository semillaRepository) {
        this.fondoCajaRepository = fondoCajaRepository;
        this.semillaRepository = semillaRepository;
    }

    /**
     * Devuelve el fondo de una fecha específica.
     * Prioridad: (1) fondo del día solicitado con registrado=true;
     * (2) fondo del día anterior más próximo con registrado=false (CA3, prellenado);
     * (3) semilla con registrado=false si no existe ningún día anterior.
     */
    public FondoCajaResponseDTO obtenerPorFecha(LocalDate fecha) {
        Optional<FondoCaja> opt = fondoCajaRepository.findByFecha(fecha);
        if (opt.isPresent()) {
            FondoCaja f = opt.get();
            return new FondoCajaResponseDTO(f.getIdFondoCaja(), f.getFecha(), escala2(f.getMonto()), true);
        }
        // Prellenar con el fondo del día anterior más próximo (CA3)
        Optional<FondoCaja> anterior = fondoCajaRepository.findFirstByFechaLessThanOrderByFechaDesc(fecha);
        if (anterior.isPresent()) {
            return new FondoCajaResponseDTO(null, fecha, escala2(anterior.get().getMonto()), false);
        }
        BigDecimal semilla = obtenerSemilla().monto();
        return new FondoCajaResponseDTO(null, fecha, semilla, false);
    }

    /**
     * Registra o actualiza el fondo del día indicado (CA1, CA2).
     * Acepta múltiples escrituras el mismo día sin restricción.
     * En caso de race condition (dos POST simultáneos para la misma fecha),
     * la DataIntegrityViolationException de la UNIQUE(fecha) se resuelve
     * reintentando con el registro ya creado por el otro request.
     */
    public FondoCajaResponseDTO registrarOActualizar(FondoCajaRequestDTO dto) {
        FondoCaja fondo = fondoCajaRepository.findByFecha(dto.fecha())
                .orElseGet(() -> FondoCaja.builder().fecha(dto.fecha()).build());
        fondo.setMonto(dto.monto());
        try {
            FondoCaja guardado = fondoCajaRepository.save(fondo);
            return new FondoCajaResponseDTO(guardado.getIdFondoCaja(), guardado.getFecha(), escala2(guardado.getMonto()), true);
        } catch (DataIntegrityViolationException e) {
            // Race condition: otro request insertó el mismo día entre el find y el save
            FondoCaja existente = fondoCajaRepository.findByFecha(dto.fecha())
                    .orElseThrow(() -> new BusinessException(
                            "Error al guardar el fondo de caja", HttpStatus.INTERNAL_SERVER_ERROR));
            existente.setMonto(dto.monto());
            FondoCaja guardado = fondoCajaRepository.save(existente);
            return new FondoCajaResponseDTO(guardado.getIdFondoCaja(), guardado.getFecha(), escala2(guardado.getMonto()), true);
        }
    }

    /**
     * Devuelve la semilla actual (CA4 lectura).
     */
    public FondoCajaSemillaResponseDTO obtenerSemilla() {
        FondoCajaSemilla s = semillaRepository.findById(ID_SEMILLA)
                .orElseThrow(() -> new BusinessException(
                        "Semilla de fondo de caja no encontrada", HttpStatus.INTERNAL_SERVER_ERROR));
        return new FondoCajaSemillaResponseDTO(s.getId(), escala2(s.getMonto()));
    }

    /**
     * Actualiza el valor semilla sin afectar fondos ya registrados (CA4 escritura).
     */
    public FondoCajaSemillaResponseDTO actualizarSemilla(FondoCajaSemillaRequestDTO dto) {
        FondoCajaSemilla s = semillaRepository.findById(ID_SEMILLA)
                .orElseThrow(() -> new BusinessException(
                        "Semilla de fondo de caja no encontrada", HttpStatus.INTERNAL_SERVER_ERROR));
        s.setMonto(dto.monto());
        FondoCajaSemilla guardada = semillaRepository.save(s);
        return new FondoCajaSemillaResponseDTO(guardada.getId(), escala2(guardada.getMonto()));
    }

    /** Devuelve la fecha de hoy en la zona horaria del negocio. */
    public LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private BigDecimal escala2(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
