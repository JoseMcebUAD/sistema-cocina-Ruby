package com.cocinarubi.presentation.controller;

import com.cocinarubi.domain.service.FondoCajaService;
import com.cocinarubi.presentation.dto.request.FondoCajaRequestDTO;
import com.cocinarubi.presentation.dto.request.FondoCajaSemillaRequestDTO;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.cocinarubi.presentation.dto.response.FondoCajaResponseDTO;
import com.cocinarubi.presentation.dto.response.FondoCajaSemillaResponseDTO;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * Endpoints para registrar, editar y consultar el fondo inicial de caja por día
 * y para gestionar la semilla de prellenado.
 * Capa: Controller — restringido a JEFA_COCINA por SecurityConfig.
 */
@RestController
@RequestMapping("/fondo-caja")
@Tag(name = "Fondo de Caja", description = "Registro del fondo inicial diario y configuración de semilla")
public class FondoCajaController {

    private final FondoCajaService fondoCajaService;

    public FondoCajaController(FondoCajaService fondoCajaService) {
        this.fondoCajaService = fondoCajaService;
    }

    /** CA5 — Consulta del fondo de un día. Si no existe, devuelve la semilla con registrado=false. */
    @GetMapping
    public ResponseEntity<ApiResponse<FondoCajaResponseDTO>> obtenerPorFecha(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Fondo de caja obtenido",
                fondoCajaService.obtenerPorFecha(fecha)));
    }

    /** CA1 — Registro del fondo del día (crea si no existe). */
    @PostMapping
    public ResponseEntity<ApiResponse<FondoCajaResponseDTO>> registrar(
            @Valid @RequestBody FondoCajaRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Fondo de caja registrado",
                        fondoCajaService.registrarOActualizar(dto)));
    }

    /** CA2 — Edición del fondo del día (actualiza si ya existe). */
    @PutMapping
    public ResponseEntity<ApiResponse<FondoCajaResponseDTO>> actualizar(
            @Valid @RequestBody FondoCajaRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Fondo de caja actualizado",
                fondoCajaService.registrarOActualizar(dto)));
    }

    /** CA4 lectura — Valor semilla actual. */
    @GetMapping("/semilla")
    public ResponseEntity<ApiResponse<FondoCajaSemillaResponseDTO>> obtenerSemilla() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Semilla obtenida",
                fondoCajaService.obtenerSemilla()));
    }

    /** CA4 escritura — Actualizar el valor semilla sin afectar fondos ya registrados. */
    @PutMapping("/semilla")
    public ResponseEntity<ApiResponse<FondoCajaSemillaResponseDTO>> actualizarSemilla(
            @Valid @RequestBody FondoCajaSemillaRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Semilla actualizada",
                fondoCajaService.actualizarSemilla(dto)));
    }
}
