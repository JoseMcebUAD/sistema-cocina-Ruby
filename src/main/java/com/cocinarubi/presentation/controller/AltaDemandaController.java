package com.cocinarubi.presentation.controller;

import com.cocinarubi.aop.SkipAudit;
import com.cocinarubi.domain.service.AltaDemandaService;
import com.cocinarubi.presentation.dto.request.AltaDemandaRequestDTO;
import com.cocinarubi.presentation.dto.response.AltaDemandaResponseDTO;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Endpoints para consultar y cambiar el modo alta demanda.
 * GET /alta-demanda  — público (web cliente lo consulta sin JWT).
 * PATCH /alta-demanda — restringido a JEFA_COCINA y COCINA por SecurityConfig.
 * Capa: Controller.
 */
@RestController
@RequestMapping("/alta-demanda")
@Tag(name = "Alta Demanda", description = "Control del modo alta demanda para regular pedidos web")
public class AltaDemandaController {

    private final AltaDemandaService altaDemandaService;

    public AltaDemandaController(AltaDemandaService altaDemandaService) {
        this.altaDemandaService = altaDemandaService;
    }

    /** Consulta el estado actual. Público: la web lo llama sin JWT al cargar el carrito. */
    @SkipAudit
    @GetMapping
    public ResponseEntity<ApiResponse<AltaDemandaResponseDTO>> getEstado() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Estado de alta demanda obtenido",
                new AltaDemandaResponseDTO(altaDemandaService.getEstado())));
    }

    /** CA1/CA2 — Activa o desactiva el modo alta demanda. Requiere JWT con rol JEFA o COCINA. */
    @PatchMapping
    public ResponseEntity<ApiResponse<AltaDemandaResponseDTO>> setEstado(
            @Valid @RequestBody AltaDemandaRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Modo alta demanda actualizado",
                altaDemandaService.setEstado(dto.getActivo())));
    }
}
