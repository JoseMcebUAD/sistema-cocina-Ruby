package com.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de integracion para la restriccion de sesion unica del rol JEFA_COCINA.
 * Capa: Integracion — levanta contexto Spring completo contra DB y Redis reales.
 *
 * <p>Los tests deben correr en orden: el estado Redis de cada escenario
 * es precondicion del siguiente.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, classes = com.cocinarubi.Application.class)
public class SesionUnicaJefaRestTest {

    // Credenciales de la DB de test (ver V1_1__seeder_roles_usuarios.sql)
    private static final String JEFA_USER = "rubi";
    private static final String JEFA_PASS = "1234";       // TODO: ajustar si difiere en la DB de test
    private static final String COCINA_USER = "ana";
    private static final String COCINA_PASS = "4321";

    @Autowired private TestRestTemplate restTemplate;

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpHeaders jsonHeaders;

    // Token de la JEFA para reutilizar en el test de logout (escenario 4)
    private String tokenJefa;

    public SesionUnicaJefaRestTest() {
        jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
    }

    @Test
    @Order(1)
    @DisplayName("CA1 — Login JEFA sin sesion activa → 200 + token")
    void loginJefa_primeraVez_exitoso() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El token no debe ser nulo");
        assertFalse(data.asText().isBlank(), "El token no debe estar vacio");

        tokenJefa = data.asText();
        System.out.println("[OK] CA1 — JEFA login exitoso, token obtenido");
    }

    @Test
    @Order(2)
    @DisplayName("CA2 — Segundo login JEFA con sesion activa → 409 SESION_JEFA_ACTIVA")
    void loginJefa_conJefaActiva_rechazado() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        JsonNode body = mapper.readTree(response.getBody());
        assertEquals("SESION_JEFA_ACTIVA", body.get("errorCode").asText());
        System.out.println("[OK] CA2 — segundo login JEFA rechazado con 409 SESION_JEFA_ACTIVA");
    }

    @Test
    @Order(3)
    @DisplayName("CA3 — Login COCINA con sesion JEFA activa → 200 (COCINA no afectada)")
    void loginCocina_conJefaActiva_exitoso() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(COCINA_USER, COCINA_PASS), jsonHeaders),
                String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El token de COCINA no debe ser nulo");
        assertFalse(data.asText().isBlank(), "El token de COCINA no debe estar vacio");
        System.out.println("[OK] CA3 — login COCINA exitoso aunque haya sesion JEFA activa");
    }

    @Test
    @Order(4)
    @DisplayName("CA4 — Logout JEFA libera sesion; nuevo login JEFA → 200")
    void loginJefa_despuesDeLogout_exitoso() throws Exception {
        assertNotNull(tokenJefa, "El token del CA1 debe estar disponible para hacer logout");

        // Logout de la JEFA
        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setContentType(MediaType.APPLICATION_JSON);
        authHeaders.setBearerAuth(tokenJefa);

        ResponseEntity<String> logoutResp = restTemplate.exchange(
                "/auth/logout", HttpMethod.POST,
                new HttpEntity<>(null, authHeaders),
                String.class
        );
        assertEquals(HttpStatus.OK, logoutResp.getStatusCode());

        // Nuevo login JEFA debe ser exitoso
        ResponseEntity<String> loginResp = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );

        assertEquals(HttpStatus.OK, loginResp.getStatusCode());
        JsonNode data = mapper.readTree(loginResp.getBody()).get("data");
        assertNotNull(data);
        assertFalse(data.asText().isBlank());

        // Limpiar: hacer logout del nuevo token para no dejar sesion activa
        HttpHeaders cleanupHeaders = new HttpHeaders();
        cleanupHeaders.setBearerAuth(data.asText());
        restTemplate.exchange("/auth/logout", HttpMethod.POST,
                new HttpEntity<>(null, cleanupHeaders), String.class);

        System.out.println("[OK] CA4 — post-logout, nuevo login JEFA exitoso");
    }

    @Test
    @Order(5)
    @DisplayName("CA5 — Login JEFA con forzar=true reemplaza sesion activa → 200")
    void loginJefa_conForzarTrue_reemplazaSesionActiva() throws Exception {
        // Crear sesion activa
        ResponseEntity<String> primerLogin = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );
        assertEquals(HttpStatus.OK, primerLogin.getStatusCode());

        // Intentar segundo login sin forzar → debe rechazar
        ResponseEntity<String> sinForzar = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBody(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );
        assertEquals(HttpStatus.CONFLICT, sinForzar.getStatusCode());

        // Mismo login con forzar=true → debe aceptar y devolver nuevo token
        ResponseEntity<String> conForzar = restTemplate.exchange(
                "/auth/login", HttpMethod.POST,
                new HttpEntity<>(loginBodyConForzar(JEFA_USER, JEFA_PASS), jsonHeaders),
                String.class
        );
        assertEquals(HttpStatus.OK, conForzar.getStatusCode());
        JsonNode data = mapper.readTree(conForzar.getBody()).get("data");
        assertNotNull(data, "El nuevo token no debe ser nulo");
        assertFalse(data.asText().isBlank(), "El nuevo token no debe estar vacio");

        // Limpiar: logout del nuevo token
        HttpHeaders cleanupHeaders = new HttpHeaders();
        cleanupHeaders.setBearerAuth(data.asText());
        restTemplate.exchange("/auth/logout", HttpMethod.POST,
                new HttpEntity<>(null, cleanupHeaders), String.class);

        System.out.println("[OK] CA5 — forzar=true reemplaza sesion activa, nuevo token valido");
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    private String loginBody(String usuario, String contrasena) {
        return """
                {"nombreUsuario": "%s", "contrasena": "%s"}
                """.formatted(usuario, contrasena);
    }

    private String loginBodyConForzar(String usuario, String contrasena) {
        return """
                {"nombreUsuario": "%s", "contrasena": "%s", "forzar": true}
                """.formatted(usuario, contrasena);
    }
}
