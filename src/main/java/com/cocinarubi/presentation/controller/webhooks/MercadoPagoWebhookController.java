package com.cocinarubi.presentation.controller.webhooks;

import com.cocinarubi.aop.SkipAudit;
import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recibe las notificaciones de pago de MercadoPago. Capa: Controller — pasa el
 * paymentId al service; la firma HMAC se valida dentro de {@code procesarNotificacion}.
 *
 * <p>Marcado {@code @SkipAudit}: las notificaciones no vienen de un usuario
 * autenticado y llenarian la tabla auditoria con eventos sistema.</p>
 *
 * <p>Formato esperado del body (ejemplo): {@code { "type": "payment", "data": { "id": "..." } }}.
 * Se ignoran eventos con {@code type != payment}.</p>
 */
@RestController
@RequestMapping("/webhooks/mercadopago")
public class MercadoPagoWebhookController {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoWebhookController.class);

    private final MercadoPagoService mercadoPagoService;

    public MercadoPagoWebhookController(MercadoPagoService mercadoPagoService) {
        this.mercadoPagoService = mercadoPagoService;
    }

    @PostMapping
    @SkipAudit
    public ResponseEntity<ApiResponse<Void>> recibir(
            @RequestBody JsonNode body,
            @RequestHeader(value = "x-signature", required = false) String xSignature,
            @RequestHeader(value = "x-request-id", required = false) String xRequestId) {

        String tipo = body.hasNonNull("type") ? body.get("type").asText() : null;
        if (tipo == null || !"payment".equalsIgnoreCase(tipo)) {
            log.info("MercadoPago webhook ignorado: type={}", tipo);
            return ResponseEntity.ok(ApiResponse.exito(200, "Evento ignorado", null));
        }

        JsonNode data = body.get("data");
        String paymentId = (data != null && data.hasNonNull("id")) ? data.get("id").asText() : null;
        if (paymentId == null || paymentId.isBlank()) {
            throw new BusinessException("payment_id ausente", HttpStatus.BAD_REQUEST);
        }

        mercadoPagoService.procesarNotificacion(paymentId, xSignature, xRequestId);
        return ResponseEntity.ok(ApiResponse.exito(200, "Notificacion procesada", null));
    }
}
