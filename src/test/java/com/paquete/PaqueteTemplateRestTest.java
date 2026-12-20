package com.paquete;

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

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Smoke test del CRUD /paquete-template. Depende de que exista al menos UNA
 * comida en la BD de test para armar la línea (si no hay, el test se salta).
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        classes = com.cocinarubi.Application.class)
public class PaqueteTemplateRestTest {

    @Autowired private JwtService jwtService;
    @Autowired private UsuarioDetailsService usuarioDetailsService;
    @Autowired private TestRestTemplate restTemplate;

    private HttpHeaders authHeaders;
    private HttpHeaders cocinaHeaders;
    private final ObjectMapper mapper = new ObjectMapper();

    private int createdId;
    private int idComidaDisponible;

    @BeforeAll
    void setUp() throws Exception {
        UserDetails jefa = usuarioDetailsService.loadUserByUsername("rubi");
        authHeaders = new HttpHeaders();
        authHeaders.setBearerAuth(jwtService.generarToken(jefa));
        authHeaders.setContentType(MediaType.APPLICATION_JSON);

        // CARD-20: /paquete-template quedó abierta a los dos roles del panel,
        // porque la tarjeta "Paquetes" de mobile no filtra por rol.
        UserDetails cocina = usuarioDetailsService.loadUserByUsername("ana");
        cocinaHeaders = new HttpHeaders();
        cocinaHeaders.setBearerAuth(jwtService.generarToken(cocina));
        cocinaHeaders.setContentType(MediaType.APPLICATION_JSON);

        // Busca una comida existente para armar la línea. Se usa /comida/todos
        // porque GET /comida devuelve una Page (data es un objeto con content),
        // y aquí hace falta la lista plana.
        ResponseEntity<String> resp = this.restTemplate.exchange(
                "/comida/todos", HttpMethod.GET, new HttpEntity<>(authHeaders), String.class);
        JsonNode data = mapper.readTree(resp.getBody()).get("data");
        if (data != null && data.isArray() && !data.isEmpty()) {
            idComidaDisponible = data.get(0).get("idComida").asInt();
        }
    }

    @Test
    @Order(1)
    @DisplayName("GET /paquete-template - Debe responder 200 con lista")
    public void findAll() throws Exception {
        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template", HttpMethod.GET, new HttpEntity<>(authHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertTrue(data.isArray());
        System.out.println("[OK] " + response.getStatusCode() + " | paquetes=" + data.size());
    }

    @Test
    @Order(2)
    @DisplayName("POST /paquete-template - Debe crear paquete con status 201")
    public void save() throws Exception {
        assumeTrue(idComidaDisponible > 0, "No hay comidas en BD para armar la línea del paquete");

        String json = """
                {
                  "nombre": "Paquete semanal REST test",
                  "descripcion": "Prueba de integración",
                  "precio": 500.00,
                  "duracionSemanas": 1,
                  "diasHabilitados": "LUN,MAR,MIE,JUE,VIE",
                  "comidasPorDia": 1,
                  "estatus": "DISPONIBLE",
                  "comidas": [
                    { "tipoProducto": "COMIDA", "idProducto": %d, "cantidad": 1 }
                  ]
                }
                """.formatted(idComidaDisponible);

        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template", HttpMethod.POST, new HttpEntity<>(json, authHeaders), String.class);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        createdId = data.get("idPaqueteTemplate").asInt();
        assertTrue(createdId > 0);
        assertEquals("LUN,MAR,MIE,JUE,VIE", data.get("diasHabilitados").asText());
        assertEquals(1, data.get("comidas").size());
        System.out.println("[OK] " + response.getStatusCode() + " | id=" + createdId);
    }

    @Test
    @Order(3)
    @DisplayName("POST /paquete-template - Debe rechazar día inválido con 400")
    public void save_diaInvalido() throws Exception {
        assumeTrue(idComidaDisponible > 0, "No hay comidas en BD");

        String json = """
                {
                  "nombre": "Paquete inválido",
                  "precio": 100.00,
                  "duracionSemanas": 1,
                  "diasHabilitados": "LUN,XYZ",
                  "comidasPorDia": 1,
                  "estatus": "DISPONIBLE",
                  "comidas": [{ "tipoProducto": "COMIDA", "idProducto": %d, "cantidad": 1 }]
                }
                """.formatted(idComidaDisponible);

        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template", HttpMethod.POST, new HttpEntity<>(json, authHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        System.out.println("[OK] día inválido → " + response.getStatusCode());
    }

    @Test
    @Order(4)
    @DisplayName("GET /paquete-template/{id} - Debe retornar el paquete")
    public void findById() throws Exception {
        assumeTrue(createdId > 0, "El POST de setup no creó paquete");

        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template/" + createdId, HttpMethod.GET, new HttpEntity<>(authHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertEquals(createdId, data.get("idPaqueteTemplate").asInt());
        System.out.println("[OK] findById " + createdId);
    }

    @Test
    @Order(5)
    @DisplayName("PUT /paquete-template/{id} - Debe actualizar estatus y precio")
    public void update() throws Exception {
        assumeTrue(createdId > 0, "El POST de setup no creó paquete");

        String json = """
                {
                  "nombre": "Paquete semanal REST test (actualizado)",
                  "descripcion": "Prueba de integración",
                  "precio": 600.00,
                  "duracionSemanas": 2,
                  "diasHabilitados": "LUN,MIE,VIE",
                  "comidasPorDia": 2,
                  "estatus": "NO_DISPONIBLE",
                  "comidas": [
                    { "tipoProducto": "COMIDA", "idProducto": %d, "cantidad": 2 }
                  ]
                }
                """.formatted(idComidaDisponible);

        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template/" + createdId, HttpMethod.PUT,
                new HttpEntity<>(json, authHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertEquals("NO_DISPONIBLE", data.get("estatus").asText());
        assertEquals(2, data.get("duracionSemanas").asInt());
        assertEquals("LUN,MIE,VIE", data.get("diasHabilitados").asText());
        System.out.println("[OK] update aplicó cambios");
    }

    @Test
    @Order(6)
    @DisplayName("DELETE /paquete-template/{id} - Debe eliminar y responder 204")
    public void delete() {
        assumeTrue(createdId > 0, "El POST de setup no creó paquete");

        ResponseEntity<Void> response = this.restTemplate.exchange(
                "/paquete-template/" + createdId, HttpMethod.DELETE,
                new HttpEntity<>(authHeaders), Void.class);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        System.out.println("[OK] delete id=" + createdId);
    }

    @Test
    @Order(7)
    @DisplayName("GET /paquete-template - COCINA también tiene acceso (CARD-20)")
    public void findAllComoCocina() throws Exception {
        ResponseEntity<String> response = this.restTemplate.exchange(
                "/paquete-template", HttpMethod.GET, new HttpEntity<>(cocinaHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertTrue(data.isArray());
        System.out.println("[OK] COCINA " + response.getStatusCode() + " | paquetes=" + data.size());
    }
}
