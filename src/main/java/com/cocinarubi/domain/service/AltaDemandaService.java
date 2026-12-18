package com.cocinarubi.domain.service;

import com.cocinarubi.dao.AltaDemandaRepository;
import com.cocinarubi.domain.entity.AltaDemanda;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.AltaDemandaResponseDTO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gestiona el estado global del modo alta demanda.
 * Capa: Service — lectura y cambio del flag que bloquea pedidos web cuando la cocina está saturada.
 */
@Service
public class AltaDemandaService {

    /** ID del único registro singleton en la tabla alta_demanda. */
    private static final int SINGLETON_ID = 1;

    private final AltaDemandaRepository altaDemandaRepository;

    public AltaDemandaService(AltaDemandaRepository altaDemandaRepository) {
        this.altaDemandaRepository = altaDemandaRepository;
    }

    /**
     * Devuelve true si el modo alta demanda está activo.
     * Devuelve false si el singleton no está inicializado (fail-open): una falla de
     * infraestructura de este feature no debe bloquear la recepción de pedidos.
     */
    public boolean getEstado() {
        return altaDemandaRepository.findById(SINGLETON_ID)
                .map(AltaDemanda::isActivo)
                .orElse(false);
    }

    /**
     * Actualiza el estado del modo alta demanda y devuelve el estado resultante.
     * Solo los roles JEFA_COCINA y COCINA pueden invocar este método (controlado en SecurityConfig).
     */
    @Transactional
    public AltaDemandaResponseDTO setEstado(boolean activo) {
        AltaDemanda altaDemanda = obtenerSingleton();
        altaDemanda.setActivo(activo);
        // AltaDemandaRepository: persiste el nuevo estado del singleton
        altaDemandaRepository.save(altaDemanda);
        return new AltaDemandaResponseDTO(altaDemanda.isActivo());
    }

    private AltaDemanda obtenerSingleton() {
        return altaDemandaRepository.findById(SINGLETON_ID)
                .orElseThrow(() -> new BusinessException(
                        "Estado de alta demanda no inicializado", HttpStatus.INTERNAL_SERVER_ERROR));
    }
}
