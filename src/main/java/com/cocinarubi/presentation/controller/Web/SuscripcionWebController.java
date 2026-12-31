package com.cocinarubi.presentation.controller.Web;

import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.domain.service.SuscripcionSemanalService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.SimularSuscripcionRequestDTO;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalCompraRequestDTO;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.cocinarubi.presentation.dto.response.PaqueteTemplateResponseDTO;
import com.cocinarubi.presentation.dto.response.SimularSuscripcionResponseDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Endpoints del canal web para compra de subscripciones.
 * Capa: Controller — presentación REST.
 *
 * <p>Este controller vive bajo {@code /web/suscripciones} que está cubierto
 * por {@link ClienteSessionFilter}: toda request debe traer un
 * {@code session_token} válido y expone el {@link Cliente} autenticado en
 * {@code request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR)}.
 * HU05 cumple el bloqueo adicional de "cliente debe estar registrado como
 * cuenta web" en {@link SuscripcionSemanalService#comprarPaquete}.</p>
 */
/**
 * <b>HU04 — Sin reembolso ni cancelación.</b> Este controller expone compra
 * y (a futuro) consulta, pero <i>no</i> expone endpoints de cancelación ni
 * reembolso, por decisión de producto. La ausencia es intencional: cualquier
 * ruta ``DELETE /web/suscripciones/{id}``, ``POST .../cancelar`` o
 * ``POST .../reembolsar`` debe resolver en 404 y mantenerse así.
 */
@RestController
@RequestMapping("/web/suscripciones")
@Tag(name = "Web - Subscripciones",
     description = "Compra de subscripciones desde el canal web (épica Paquete · HU05). "
             + "NO admite cancelación ni reembolso — ver HU04.")
public class SuscripcionWebController {

    private final SuscripcionSemanalService suscripcionSemanalService;
    private final PaqueteTemplateService paqueteTemplateService;

    public SuscripcionWebController(SuscripcionSemanalService suscripcionSemanalService,
                                    PaqueteTemplateService paqueteTemplateService) {
        this.suscripcionSemanalService = suscripcionSemanalService;
        this.paqueteTemplateService = paqueteTemplateService;
    }

    @GetMapping("/mi-activa")
    @Operation(summary = "Devuelve la subscripción activa del cliente (si hay)",
               description = "HU26. Busca por uuid_cliente del Cliente autenticado para no "
                       + "exponer el idCuentaClienteWeb en el GET. Retorna data=null si no hay activa.")
    public ResponseEntity<ApiResponse<SuscripcionSemanalResponseDTO>> miActiva(HttpServletRequest request) {
        Cliente cliente = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (cliente == null) {
            throw new BusinessException("Sesión requerida", HttpStatus.UNAUTHORIZED, ErrorCode.CLIENTE_NO_REGISTRADO);
        }
        return suscripcionSemanalService.buscarActivaPorUuid(cliente.getUuidCliente())
                .map(dto -> ResponseEntity.ok(ApiResponse.exito(200, "Subscripción activa", dto)))
                .orElseGet(() -> ResponseEntity.ok(ApiResponse.exito(200, "Sin subscripción activa", null)));
    }

    @GetMapping("/mias")
    @Operation(summary = "Lista las subscripciones vigentes o pendientes del cliente",
               description = "Devuelve TODAS las subscripciones del cliente que hoy cuentan: las "
                       + "activas y las pendientes de que la cocina confirme el pago. Es el mismo "
                       + "conjunto que mira la regla de no acumulable para decidir si responde 409 "
                       + "al comprar, de modo que el carrito pueda anticipar esa decision en vez de "
                       + "adivinarla. A diferencia de /mi-activa, que devuelve una sola y solo si "
                       + "esta activa, aqui vienen todas y con su campo `activo`, asi que el front "
                       + "distingue 'pendiente' de 'no tiene'. Resuelve por la cuenta web del "
                       + "cliente autenticado cuando la tiene -que es la clave que usa la regla de "
                       + "bloqueo- y cae al uuid_cliente del dispositivo cuando compro sin cuenta. "
                       + "Nunca toma el identificador por parametro (anti-IDOR). Lista vacia si no "
                       + "tiene ninguna.")
    public ResponseEntity<ApiResponse<List<SuscripcionSemanalResponseDTO>>> mias(HttpServletRequest request) {
        Cliente cliente = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (cliente == null) {
            throw new BusinessException("Sesión requerida", HttpStatus.UNAUTHORIZED, ErrorCode.CLIENTE_NO_REGISTRADO);
        }
        List<SuscripcionSemanalResponseDTO> suscripciones = suscripcionSemanalService
                .listarVigentesOPendientes(cliente.getIdCuentaClienteWeb(), cliente.getUuidCliente());
        return ResponseEntity.ok(ApiResponse.exito(200, "Subscripciones del cliente", suscripciones));
    }

    @GetMapping("/catalogo")
    @Operation(summary = "Lista paquetes DISPONIBLES para comprar",
               description = "Reusa PaqueteTemplate.findDisponibles. Requiere session_token "
                       + "(cualquier visitante del carrito), pero la UI debe ocultar el flujo "
                       + "para quien no tenga cuenta web (HU25 CA1).")
    public ResponseEntity<ApiResponse<List<PaqueteTemplateResponseDTO>>> catalogo() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Paquetes disponibles",
                paqueteTemplateService.findDisponibles()));
    }

    @PostMapping("/simular")
    @Operation(summary = "Simula qué items del carrito cubre la subscripción activa",
               description = "No persiste nada: devuelve, por línea del carrito, cuántas unidades "
                       + "entran en el cupo diario y a qué monto equivalen (comida.precioMedia). "
                       + "El checkout del web lo usa para pintar el tachado y bajar el total. Si el "
                       + "cliente no tiene subscripción, devuelve tieneSubscripcionActiva=false y 0 "
                       + "en todos los montos. Fuente autoritativa del precio: la entidad Comida.")
    public ResponseEntity<ApiResponse<SimularSuscripcionResponseDTO>> simular(
            @Valid @RequestBody SimularSuscripcionRequestDTO dto,
            HttpServletRequest request) {
        Cliente cliente = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (cliente == null) {
            throw new BusinessException(
                    "Sesión requerida", HttpStatus.UNAUTHORIZED, ErrorCode.CLIENTE_NO_REGISTRADO);
        }
        return ResponseEntity.ok(ApiResponse.exito(200, "Simulación de cobertura",
                suscripcionSemanalService.simular(cliente.getUuidCliente(), dto)));
    }

    @PostMapping("/comprar")
    @Operation(summary = "Compra una subscripción",
               description = "Requiere cuenta web registrada (HU05). Falla con 401 "
                       + "CLIENTE_NO_REGISTRADO si el cliente no tiene cuenta.")
    public ResponseEntity<ApiResponse<SuscripcionSemanalResponseDTO>> comprar(
            @Valid @RequestBody SuscripcionSemanalCompraRequestDTO dto,
            HttpServletRequest request) {
        Cliente cliente = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        // Sanity check: el filter ya rechaza sin session_token, pero si el filter
        // se mal-configurara, defendemos el endpoint acá en vez de confiar.
        if (cliente == null) {
            throw new BusinessException(
                    "Sesión requerida", HttpStatus.UNAUTHORIZED, ErrorCode.CLIENTE_NO_REGISTRADO);
        }

        // El canal web FUERZA origen=WEB (no confía en lo que mande el cliente) y
        // usa el uuid del Cliente autenticado para evitar IDOR vía body.
        dto.setOrigen(OrigenSuscripcion.WEB);
        dto.setUuidCliente(cliente.getUuidCliente());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Subscripción creada correctamente",
                        suscripcionSemanalService.comprarPaquete(dto)));
    }
}
