package com.mercadopago;

import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.controller.webhooks.MercadoPagoWebhookController;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MercadoPagoWebhookControllerTest {

    @Mock private MercadoPagoService service;
    private MercadoPagoWebhookController controller;
    private final ObjectMapper om = new ObjectMapper();

    @BeforeEach
    void setUp() {
        controller = new MercadoPagoWebhookController(service);
    }

    @Test
    void eventoNoPayment_ignora() throws Exception {
        JsonNode body = om.readTree("{\"type\":\"plan\",\"data\":{\"id\":\"1\"}}");
        ResponseEntity<ApiResponse<Void>> resp = controller.recibir(body, "sig", "req");
        assertEquals(200, resp.getStatusCode().value());
        verify(service, never()).procesarNotificacion(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void paymentSinId_lanza400() throws Exception {
        JsonNode body = om.readTree("{\"type\":\"payment\",\"data\":{}}");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.recibir(body, "sig", "req"));
        assertEquals(400, ex.getHttpStatus().value());
    }

    @Test
    void paymentConId_delegaAlService() throws Exception {
        JsonNode body = om.readTree("{\"type\":\"payment\",\"data\":{\"id\":\"12345\"}}");
        ResponseEntity<ApiResponse<Void>> resp = controller.recibir(body, "ts=1,v1=abc", "req-7");
        assertEquals(200, resp.getStatusCode().value());
        verify(service).procesarNotificacion("12345", "ts=1,v1=abc", "req-7");
    }

    @Test
    void firmaInvalida_propagaExcepcion() throws Exception {
        JsonNode body = om.readTree("{\"type\":\"payment\",\"data\":{\"id\":\"12345\"}}");
        doThrow(new BusinessException("Firma invalida", org.springframework.http.HttpStatus.UNAUTHORIZED))
                .when(service).procesarNotificacion(
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> controller.recibir(body, "sig-fake", "req-7"));
        assertEquals(401, ex.getHttpStatus().value());
    }
}
