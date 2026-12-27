package com.oferta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.cocinarubi.presentation.security.JwtService;
import com.cocinarubi.presentation.security.UsuarioDetailsService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas de integración para CARD-14: selección explícita de ofertas en el canal WEB.
 * Verifica el endpoint GET /web/ofertas (filtrado por tipoPedido) y la validación de
 * restricciones al crear pedidos WEB con ofertas pre-seleccionadas.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, classes = com.cocinarubi.Application.class)
public class OfertaWebSeleccionIntegrationTest {

    @Autowired private JwtService jwtService;
    @Autowired private UsuarioDetailsService usuarioDetailsService;
    @Autowired private TestRestTemplate restTemplate;

    private HttpHeaders authHeaders;
    private final ObjectMapper mapper = new ObjectMapper();

    private int testProductoId;
    private int ofertaSinRestriccionId;
    private int ofertaDomicilioId;
    private int pedidoWebId;

    private static final double PRECIO_PRODUCTO = 25.00;
    private static final double PRECIO_OFERTA_SIN = 20.00;
    private static final double PRECIO_OFERTA_DOM = 18.00;

    @BeforeAll
    void setUp() throws Exception {
        UserDetails jefa = usuarioDetailsService.loadUserByUsername("rubi");
        authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(jwtService.generarToken(jefa));
        authHeaders.setContentType(MediaType.APPLICATION_JSON);

        // ProductoCocina en idCategoria=1 usado en las líneas de las ofertas
        String productoJson = String.format(Locale.US, """
                {
                  "nombreProducto": "Producto Test WEB Seleccion",
                  "precioDomicilio": 30.00,
                  "precioNormal": %.2f,
                  "estatus": "DISPONIBLE",
                  "destacado": false,
                  "idCategoria": 1,
                  "idSubcategorias": [],
                  "saltarConfirmacion": true
                }
                """, PRECIO_PRODUCTO);
        ResponseEntity<String> productoResp = restTemplate.exchange(
                "/producto-cocina", HttpMethod.POST, new HttpEntity<>(productoJson, authHeaders), String.class);
        assertEquals(HttpStatus.CREATED, productoResp.getStatusCode(),
                "Fallo al crear producto de prueba: " + productoResp.getBody());
        testProductoId = mapper.readTree(productoResp.getBody()).get("data").get("idProductoCocina").asInt();

        // Oferta sin restricción de tipoPedido (aplica a PICK_UP, DOMICILIO, MOSTRADOR)
        String ofertaSinJson = String.format(Locale.US, """
                {
                  "nombre": "Oferta WEB Test Sin Restriccion",
                  "tipo": "REGLA",
                  "precioOferta": %.2f,
                  "prioridad": 20,
                  "activo": true,
                  "lineas": [
                    { "modoMatch": "PRODUCTO_GENERAL", "cantidad": 1 }
                  ]
                }
                """, PRECIO_OFERTA_SIN);
        ResponseEntity<String> ofertaSinResp = restTemplate.exchange(
                "/oferta", HttpMethod.POST, new HttpEntity<>(ofertaSinJson, authHeaders), String.class);
        assertEquals(HttpStatus.CREATED, ofertaSinResp.getStatusCode(),
                "Fallo al crear oferta sin restricción: " + ofertaSinResp.getBody());
        ofertaSinRestriccionId = mapper.readTree(ofertaSinResp.getBody()).get("data").get("idOferta").asInt();

        // Oferta restringida a DOMICILIO
        String ofertaDomJson = String.format(Locale.US, """
                {
                  "nombre": "Oferta WEB Test Solo Domicilio",
                  "tipo": "REGLA",
                  "precioOferta": %.2f,
                  "prioridad": 21,
                  "activo": true,
                  "tiposPedidoRestriccion": ["DOMICILIO"],
                  "lineas": [
                    { "modoMatch": "PRODUCTO_GENERAL", "cantidad": 1 }
                  ]
                }
                """, PRECIO_OFERTA_DOM);
        ResponseEntity<String> ofertaDomResp = restTemplate.exchange(
                "/oferta", HttpMethod.POST, new HttpEntity<>(ofertaDomJson, authHeaders), String.class);
        assertEquals(HttpStatus.CREATED, ofertaDomResp.getStatusCode(),
                "Fallo al crear oferta DOMICILIO: " + ofertaDomResp.getBody());
        ofertaDomicilioId = mapper.readTree(ofertaDomResp.getBody()).get("data").get("idOferta").asInt();

        System.out.println("[SETUP] productoId=" + testProductoId
                + " ofertaSinRestriccionId=" + ofertaSinRestriccionId
                + " ofertaDomicilioId=" + ofertaDomicilioId);
    }

    @AfterAll
    void tearDown() {
        if (pedidoWebId > 0) {
            restTemplate.exchange("/pedido/" + pedidoWebId, HttpMethod.DELETE,
                    new HttpEntity<>(authHeaders), String.class);
        }
        if (ofertaDomicilioId > 0) {
            restTemplate.exchange("/oferta/" + ofertaDomicilioId + "?saltarConfirmacion=true",
                    HttpMethod.DELETE, new HttpEntity<>(authHeaders), String.class);
        }
        if (ofertaSinRestriccionId > 0) {
            restTemplate.exchange("/oferta/" + ofertaSinRestriccionId + "?saltarConfirmacion=true",
                    HttpMethod.DELETE, new HttpEntity<>(authHeaders), String.class);
        }
        if (testProductoId > 0) {
            restTemplate.exchange("/producto-cocina/" + testProductoId,
                    HttpMethod.DELETE, new HttpEntity<>(authHeaders), String.class);
        }
        System.out.println("[TEARDOWN] datos de prueba eliminados");
    }

    // -------------------------------------------------------------------------
    // Test 1: GET /web/ofertas?tipoPedido=PICK_UP → oferta sin restricción presente,
    //         oferta DOMICILIO ausente
    // -------------------------------------------------------------------------

    @Test @Order(1)
    @DisplayName("GET /web/ofertas?tipoPedido=PICK_UP → solo ofertas sin restricción o con PICK_UP")
    void getOfertasParaWeb_pickUp_excluyeDomicilio() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/ofertas?tipoPedido=PICK_UP", HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertTrue(data.isArray(), "data debe ser un array");

        // La oferta sin restricción debe estar presente
        boolean tieneSinRestriccion = false;
        boolean tieneDomicilio = false;
        for (JsonNode oferta : data) {
            int id = oferta.get("idOferta").asInt();
            if (id == ofertaSinRestriccionId) tieneSinRestriccion = true;
            if (id == ofertaDomicilioId) tieneDomicilio = true;
        }
        assertTrue(tieneSinRestriccion, "La oferta sin restricción debe aparecer en PICK_UP");
        assertFalse(tieneDomicilio, "La oferta restringida a DOMICILIO NO debe aparecer en PICK_UP");
        System.out.println("[OK] GET /web/ofertas?tipoPedido=PICK_UP → " + data.size() + " oferta(s)");
    }

    // -------------------------------------------------------------------------
    // Test 2: GET /web/ofertas?tipoPedido=DOMICILIO → ambas ofertas presentes
    // -------------------------------------------------------------------------

    @Test @Order(2)
    @DisplayName("GET /web/ofertas?tipoPedido=DOMICILIO → incluye oferta sin restricción y oferta DOMICILIO")
    void getOfertasParaWeb_domicilio_incluyeAmbas() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/ofertas?tipoPedido=DOMICILIO", HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertTrue(data.isArray());

        boolean tieneSinRestriccion = false;
        boolean tieneDomicilio = false;
        for (JsonNode oferta : data) {
            int id = oferta.get("idOferta").asInt();
            if (id == ofertaSinRestriccionId) tieneSinRestriccion = true;
            if (id == ofertaDomicilioId) tieneDomicilio = true;
        }
        assertTrue(tieneSinRestriccion, "La oferta sin restricción debe aparecer en DOMICILIO");
        assertTrue(tieneDomicilio, "La oferta DOMICILIO debe aparecer en DOMICILIO");
        System.out.println("[OK] GET /web/ofertas?tipoPedido=DOMICILIO → " + data.size() + " oferta(s)");
    }

    // -------------------------------------------------------------------------
    // Test 3: WEB pedido PICK_UP con oferta sin restricción → 201, ofertasAplicadas
    // -------------------------------------------------------------------------

    @Test @Order(3)
    @DisplayName("WEB pedido PICK_UP con oferta sin restricción → 201, ofertasAplicadas.size=1")
    void webPedido_ofertaSinRestriccion_aplicaCorrectamente() throws Exception {
        String json = String.format(Locale.US, """
                {
                  "metodoPagoPrincipal": "EFECTIVO",
                  "tipoPedido": "PICK_UP",
                  "pedidoCreadoDesde": "WEB",
                  "nombreCliente": "Test WEB Oferta Aplicada",
                  "productosCocina": [
                    { "idProductoCocina": %d, "precioUnitario": %.2f, "cantidad": 1 }
                  ],
                  "ofertas": [
                    {
                      "idOferta": %d,
                      "lineas": [
                        { "tipoEntidad": "PRODUCTO_COCINA", "idProducto": %d }
                      ]
                    }
                  ],
                  "saltarConfirmacion": true
                }
                """,
                testProductoId, PRECIO_PRODUCTO,
                ofertaSinRestriccionId, testProductoId);

        ResponseEntity<String> response = restTemplate.exchange(
                "/pedido", HttpMethod.POST, new HttpEntity<>(json, authHeaders), String.class);

        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "WEB pedido con oferta válida debe retornar 201: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        pedidoWebId = data.get("idPedido").asInt();

        JsonNode ofertasAplicadas = data.get("ofertasAplicadas");
        assertNotNull(ofertasAplicadas);
        assertEquals(1, ofertasAplicadas.size(), "Debe haber exactamente 1 oferta aplicada");
        assertEquals(ofertaSinRestriccionId, ofertasAplicadas.get(0).get("idOferta").asInt());
        assertEquals(PRECIO_OFERTA_SIN, ofertasAplicadas.get(0).get("precioAplicado").asDouble(), 0.01);

        // ahorro = 25 - 20 = 5
        assertEquals(PRECIO_PRODUCTO - PRECIO_OFERTA_SIN,
                ofertasAplicadas.get(0).get("ahorro").asDouble(), 0.01);

        System.out.println("[OK] WEB oferta sin restricción en PICK_UP → pedidoId=" + pedidoWebId
                + " ahorro=" + ofertasAplicadas.get(0).get("ahorro").asDouble());
    }

    // -------------------------------------------------------------------------
    // Test 4: WEB pedido PICK_UP con oferta restringida a DOMICILIO → 400
    // -------------------------------------------------------------------------

    @Test @Order(4)
    @DisplayName("WEB pedido PICK_UP con oferta restringida a DOMICILIO → 400")
    void webPedido_ofertaDomicilio_enPickUp_retorna400() throws Exception {
        String json = String.format(Locale.US, """
                {
                  "metodoPagoPrincipal": "EFECTIVO",
                  "tipoPedido": "PICK_UP",
                  "pedidoCreadoDesde": "WEB",
                  "nombreCliente": "Test WEB Oferta Restriccion",
                  "productosCocina": [
                    { "idProductoCocina": %d, "precioUnitario": %.2f, "cantidad": 1 }
                  ],
                  "ofertas": [
                    {
                      "idOferta": %d,
                      "lineas": [
                        { "tipoEntidad": "PRODUCTO_COCINA", "idProducto": %d }
                      ]
                    }
                  ],
                  "saltarConfirmacion": true
                }
                """,
                testProductoId, PRECIO_PRODUCTO,
                ofertaDomicilioId, testProductoId);

        ResponseEntity<String> response = restTemplate.exchange(
                "/pedido", HttpMethod.POST, new HttpEntity<>(json, authHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        JsonNode body = mapper.readTree(response.getBody());
        String msg = body.get("message").asText();
        assertTrue(msg.toLowerCase().contains("domicilio") || msg.toLowerCase().contains("tipo"),
                "El mensaje debe indicar la restricción de tipo: " + msg);
        System.out.println("[OK] WEB oferta DOMICILIO en PICK_UP → 400: " + msg);
    }
}
