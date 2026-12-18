package com.cocinarubi.presentation.controller;

import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.presentation.dto.request.PaqueteTemplateRequestDTO;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.cocinarubi.presentation.dto.response.PaqueteTemplateResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * CRUD admin del template de Paquete-subscripción semanal.
 * Capa: Controller — presentación REST.
 *
 * <p>El template se edita libremente; las compras ya realizadas conservan su
 * snapshot inmutable en {@code suscripcion_semanal} (HU02).</p>
 */
@RestController
@RequestMapping("/paquete-template")
@Tag(name = "Paquete Template",
     description = "CRUD admin del template de paquete-subscripción semanal (épica Paquete · HU01)")
public class PaqueteTemplateController {

    private final PaqueteTemplateService paqueteTemplateService;

    public PaqueteTemplateController(PaqueteTemplateService paqueteTemplateService) {
        this.paqueteTemplateService = paqueteTemplateService;
    }

    @GetMapping
    @Operation(summary = "Lista completa de paquetes (incluye todos los estatus)")
    public ResponseEntity<ApiResponse<List<PaqueteTemplateResponseDTO>>> findAll() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquetes obtenidos correctamente",
                paqueteTemplateService.findAll()));
    }

    @GetMapping("/paginado")
    @Operation(summary = "Lista paginada de paquetes")
    public ResponseEntity<ApiResponse<Page<PaqueteTemplateResponseDTO>>> findAllPaginado(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquetes obtenidos correctamente",
                paqueteTemplateService.findAllPaginado(PageRequest.of(page, size))));
    }

    @GetMapping("/disponibles")
    @Operation(summary = "Lista de paquetes DISPONIBLES (para el catálogo del cliente)")
    public ResponseEntity<ApiResponse<List<PaqueteTemplateResponseDTO>>> findDisponibles() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquetes disponibles obtenidos correctamente",
                paqueteTemplateService.findDisponibles()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<PaqueteTemplateResponseDTO>> findById(@PathVariable int id) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquete encontrado",
                paqueteTemplateService.findById(id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<PaqueteTemplateResponseDTO>> save(
            @Valid @RequestBody PaqueteTemplateRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Paquete creado correctamente",
                        paqueteTemplateService.save(dto)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<PaqueteTemplateResponseDTO>> update(
            @PathVariable int id,
            @Valid @RequestBody PaqueteTemplateRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquete actualizado correctamente",
                paqueteTemplateService.update(id, dto)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable int id) {
        paqueteTemplateService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
