package com.clienteweb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.cocinarubi.presentation.security.JwtService;
import com.cocinarubi.presentation.security.UsuarioDetailsService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, classes = com.cocinarubi.Application.class)
public class ClienteWebRestTest {

    @Autowired private JwtService jwtService;
    @Autowired private UsuarioDetailsService usuarioDetailsService;
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private com.cocinarubi.dao.ClienteRepository clienteRepositoryForTest;

    @Value("${mercadopago.access-token:}")
    private String mpAccessToken;

    private HttpHeaders adminHeaders;
    private HttpHeaders webHeaders;
    private HttpHeaders emptyHeaders;

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final String uuidCliente = "web-test-" + UUID.randomUUID().toString().substring(0, 8);

    private String sessionToken;
    private int testProductoId;
    private int testComidaId;
    private int createdPedidoId;

    // Cuenta web de prueba para los tests de login (HU23)
    private final String testCorreo = "test-" + UUID.randomUUID().toString().substring(0, 8) + "@testcocinarubi.com";
    private final String testPassword = "Password123!";

    @BeforeAll
    void setUp() throws Exception {
        UserDetails jefa = usuarioDetailsService.loadUserByUsername("rubi");
        adminHeaders = new HttpHeaders();
        adminHeaders.setBearerAuth(jwtService.generarToken(jefa));
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);

        emptyHeaders = new HttpHeaders();
        emptyHeaders.setContentType(MediaType.APPLICATION_JSON);
        // WebCsrfFilter: mutaciones a /web/** requieren el header custom para forzar preflight CORS
        emptyHeaders.add("X-Fingerprint", "test-fp-" + UUID.randomUUID());

        // Crear producto de prueba con JWT admin para usarlo en pedidos web
        String productoJson = """
                {
                  "nombreProducto": "Agua Web Test",
                  "precioDomicilio": 90.00,
                  "precioNormal": 90.00,
                  "estatus": "DISPONIBLE",
                  "destacado": false,
                  "idCategoria": 1,
                  "idSubcategorias": [],
                  "saltarConfirmacion": true
                }
                """;
        ResponseEntity<String> productoResp = restTemplate.exchange(
                "/producto-cocina", HttpMethod.POST, new HttpEntity<>(productoJson, adminHeaders), String.class
        );
        testProductoId = mapper.readTree(productoResp.getBody()).get("data").get("idProductoCocina").asInt();
        System.out.println("[SETUP] testProductoId=" + testProductoId);

        // Comida mínima para el test de complementos vacíos en canal WEB (card-114)
        String comidaJson = """
                {
                  "uuidComida": "web-test-comida-sin-comp",
                  "nombreComida": "Comida Web Test Sin Complementos",
                  "descripcion": "Para probar complementos:[] en canal WEB",
                  "precioMedia": 60.00,
                  "precioEntera": 90.00,
                  "estatus": "DISPONIBLE",
                  "destacado": false,
                  "limiteComplemento": 3,
                  "tipoComida": "FIJA"
                }
                """;
        ResponseEntity<String> comidaResp = restTemplate.exchange(
                "/comida", HttpMethod.POST, new HttpEntity<>(comidaJson, adminHeaders), String.class);
        testComidaId = mapper.readTree(comidaResp.getBody()).get("data").get("idComida").asInt();
        System.out.println("[SETUP] testComidaId=" + testComidaId);
    }

    @AfterAll
    void tearDown() {
        if (createdPedidoId > 0) {
            restTemplate.exchange("/pedido/" + createdPedidoId, HttpMethod.DELETE,
                    new HttpEntity<>(adminHeaders), String.class);
        }
        if (testProductoId > 0) {
            restTemplate.exchange("/producto-cocina/" + testProductoId, HttpMethod.DELETE,
                    new HttpEntity<>(adminHeaders), String.class);
        }
        if (testComidaId > 0) {
            restTemplate.exchange("/comida/" + testComidaId, HttpMethod.DELETE,
                    new HttpEntity<>(adminHeaders), String.class);
        }
        System.out.println("[TEARDOWN] datos de prueba eliminados");
    }

    @Test
    @Order(1)
    @DisplayName("POST /web/sesion - Cliente nuevo debe recibir session_token por cookie HttpOnly")
    public void sesion_clienteNuevo() throws Exception {
        String json = """
                {
                  "uuidCliente": "%s",
                  "userAgent": "Mozilla/5.0 Test",
                  "screenWidth": 1920,
                  "screenHeight": 1080,
                  "timezone": "America/Merida",
                  "language": "es-MX",
                  "colorDepth": 24,
                  "ipAddress": "127.0.0.1"
                }
                """.formatted(uuidCliente);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/sesion", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/sesion (cliente nuevo) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        // El sessionToken ya no viaja en el body por seguridad; se envia por cookie HttpOnly
        assertNull(data.get("sessionToken"),
                "sessionToken no debe aparecer en el body — solo por cookie. Body: " + response.getBody());
        assertNotNull(data.get("tokenExpiracion"), "Falta el campo 'tokenExpiracion' en la respuesta: " + response.getBody());
        assertEquals(uuidCliente, data.get("uuidCliente").asText(),
                "El uuidCliente retornado no coincide. Body: " + response.getBody());

        sessionToken = extraerSessionTokenDeCookie(response);
        assertNotNull(sessionToken, "Se esperaba cookie session_token en Set-Cookie. Headers: " + response.getHeaders());
        assertFalse(sessionToken.isBlank(), "session_token en cookie no debe estar vacío");

        webHeaders = new HttpHeaders();
        webHeaders.setBearerAuth(sessionToken);
        webHeaders.setContentType(MediaType.APPLICATION_JSON);
        webHeaders.add("X-Fingerprint", "test-fp-" + UUID.randomUUID());

        System.out.println("[OK] sesion nueva | token=" + sessionToken.substring(0, 8) + "...");
    }

    private String extraerSessionTokenDeCookie(ResponseEntity<String> response) {
        return extraerCookieDeLista(response, "session_token");
    }

    private String extraerCookieDeLista(ResponseEntity<String> response, String nombreCookie) {
        java.util.List<String> setCookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (setCookies == null) return null;
        String prefijo = nombreCookie + "=";
        for (String c : setCookies) {
            if (c.startsWith(prefijo)) {
                int end = c.indexOf(';');
                return end > 0 ? c.substring(prefijo.length(), end) : c.substring(prefijo.length());
            }
        }
        return null;
    }

    @Test
    @Order(2)
    @DisplayName("POST /web/sesion - Misma UUID no reemite cookie session_token si el actual sigue vigente")
    public void sesion_clienteExistente_mismToken() throws Exception {
        String json = """
                {
                  "uuidCliente": "%s",
                  "userAgent": "Mozilla/5.0 Test v2",
                  "screenWidth": 1920,
                  "screenHeight": 1080,
                  "timezone": "America/Merida",
                  "language": "es-MX",
                  "colorDepth": 24,
                  "ipAddress": "127.0.0.2"
                }
                """.formatted(uuidCliente);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/sesion", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/sesion (cliente existente) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertNull(data.get("sessionToken"),
                "sessionToken no debe aparecer en el body — solo por cookie. Body: " + response.getBody());
        // Con token vigente el service NO reemite cookie session_token para no rotar innecesariamente
        assertNull(extraerSessionTokenDeCookie(response),
                "No se debe reemitir cookie session_token cuando el token vigente aun sirve");
        System.out.println("[OK] sesion existente | cookie no reemitida");
    }

    @Test
    @Order(3)
    @DisplayName("GET /web/rutas - Debe retornar solo rutas activas con idRuta y uuidRuta")
    public void rutas_publicas() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/rutas", HttpMethod.GET, new HttpEntity<>(emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/rutas falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.isArray(), "Se esperaba un array en 'data', tipo recibido: " + data.getNodeType());
        for (JsonNode ruta : data) {
            assertTrue(ruta.has("idRuta"), "Debe exponer idRuta para usarlo en pedidos. Ruta: " + ruta);
            assertTrue(ruta.has("uuidRuta"), "Falta el campo 'uuidRuta' en la ruta: " + ruta);
            assertTrue(ruta.get("active").asBoolean(), "Solo deben aparecer rutas activas. Ruta: " + ruta);
        }
        System.out.println("[OK] rutas | count=" + data.size());
    }

    @Test
    @Order(4)
    @DisplayName("GET /menu-web - Con token válido debe retornar el menú completo")
    public void menuWeb_conToken() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/menu-web", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /menu-web con token válido falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        System.out.println("[OK] menu-web con token | status=" + response.getStatusCode());
    }

    @Test
    @Order(5)
    @DisplayName("GET /menu-web - Sin token debe responder 401")
    public void menuWeb_sinToken() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/menu-web", HttpMethod.GET, new HttpEntity<>(emptyHeaders), String.class
        );
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "Se esperaba 401 sin token en GET /menu-web. Body: " + response.getBody());
        System.out.println("[OK] menu-web sin token → 401");
    }

    @Test
    @Order(6)
    @DisplayName("GET /web/pedidos - Con token válido debe retornar un Page con content (puede estar vacío)")
    public void ultimosPedidos_conToken() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/pedidos falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        JsonNode content = data.get("content");
        assertNotNull(content, "El Page debe exponer el campo 'content'. Body: " + response.getBody());
        assertTrue(content.isArray(), "Se esperaba un array en 'data.content', tipo recibido: " + content.getNodeType());
        System.out.println("[OK] ultimos pedidos | count=" + content.size());
    }

    @Test
    @Order(7)
    @DisplayName("GET /web/pedidos - Sin token debe responder 401")
    public void ultimosPedidos_sinToken() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos", HttpMethod.GET, new HttpEntity<>(emptyHeaders), String.class
        );
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "Se esperaba 401 sin token en GET /web/pedidos. Body: " + response.getBody());
        System.out.println("[OK] ultimos pedidos sin token → 401");
    }

    @Test
    @Order(8)
    @DisplayName("POST /web/pedidos - Con token válido debe crear un pedido y retornar 201")
    public void crearPedido_conToken() throws Exception {
        String json = """
                {
                  "metodoPagoPrincipal": "EFECTIVO",
                  "tipoPedido": "PICK_UP",
                  "pedidoCreadoDesde": "WEB",
                  "pagoClientePrincipal": 90.00,
                  "uuidCliente": "%s",
                  "nombreCliente": "Cliente Web Test",
                  "comidas": [],
                  "desayunos": [],
                  "basicos": [],
                  "productosCocina": [
                    {"idProductoCocina": %d, "precioUnitario": 90.00, "cantidad": 1}
                  ],
                  "combos": [],
                  "saltarConfirmacion": true
                }
                """.formatted(uuidCliente, testProductoId);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos", HttpMethod.POST, new HttpEntity<>(json, webHeaders), String.class
        );

        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "POST /web/pedidos falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        createdPedidoId = data.get("idPedido").asInt();
        assertTrue(createdPedidoId > 0, "idPedido inválido tras crear pedido web. Body: " + response.getBody());
        assertEquals("WEB", data.get("pedidoCreadoDesde").asText(),
                "El campo 'pedidoCreadoDesde' no es 'WEB'. Body: " + response.getBody());
        System.out.println("[OK] pedido creado | id=" + createdPedidoId);
    }

    @Test
    @Order(9)
    @DisplayName("PUT /web/pedidos/{id} - Con token válido debe actualizar el pedido")
    public void actualizarPedido_conToken() throws Exception {
        String json = """
                {
                  "metodoPagoPrincipal": "EFECTIVO",
                  "tipoPedido": "PICK_UP",
                  "pedidoCreadoDesde": "WEB",
                  "pagoClientePrincipal": 180.00,
                  "uuidCliente": "%s",
                  "nombreCliente": "Cliente Web Test Actualizado",
                  "comidas": [],
                  "desayunos": [],
                  "basicos": [],
                  "productosCocina": [
                    {"idProductoCocina": %d, "precioUnitario": 90.00, "cantidad": 2}
                  ],
                  "combos": [],
                  "saltarConfirmacion": true
                }
                """.formatted(uuidCliente, testProductoId);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos/" + createdPedidoId, HttpMethod.PUT,
                new HttpEntity<>(json, webHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "PUT /web/pedidos/" + createdPedidoId + " falló. Body: " + response.getBody());
        System.out.println("[OK] pedido actualizado | id=" + createdPedidoId);
    }

    @Test
    @Order(10)
    @DisplayName("GET /web/pedidos - Sin parametros debe devolver un Page valido con size default 10")
    public void ultimosPedidos_paginado_sinParametros_devuelvePageValida() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/pedidos (paginado default) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        JsonNode content = data.get("content");
        assertNotNull(content, "El Page debe exponer el campo 'content'. Body: " + response.getBody());
        assertTrue(content.isArray(), "Se esperaba un array en 'data.content'. Body: " + response.getBody());
        assertEquals(5, data.get("size").asInt(),
                "Sin parametros y usuario anonimo, el size debe ser 5 (cap CARD-101). Body: " + response.getBody());
        assertEquals(0, data.get("number").asInt(),
                "Sin parametros, number debe ser 0. Body: " + response.getBody());
        assertTrue(content.size() <= 5,
                "No debe retornar más elementos que el size efectivo (cap anonimo=5). Body: " + response.getBody());
        System.out.println("[OK] pedidos paginado default | count=" + content.size());
    }

    @Test
    @Order(11)
    @DisplayName("GET /web/pedidos?page=0&size=5 - Debe honrar los parametros de paginacion")
    public void ultimosPedidos_conParametros_paginaCorrecta() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos?page=0&size=5", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/pedidos?page=0&size=5 falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        JsonNode content = data.get("content");
        assertNotNull(content, "El Page debe exponer el campo 'content'. Body: " + response.getBody());
        assertTrue(content.isArray(), "Se esperaba un array en 'data.content'. Body: " + response.getBody());
        assertEquals(5, data.get("size").asInt(),
                "El size debe reflejar el parametro enviado. Body: " + response.getBody());
        assertEquals(0, data.get("number").asInt(),
                "El number debe reflejar el parametro enviado. Body: " + response.getBody());
        assertTrue(content.size() <= 5,
                "content no puede superar el size solicitado. Body: " + response.getBody());
        System.out.println("[OK] pedidos paginado explicito | count=" + content.size());
    }

    // ── HU23: Login y recuperación de contraseña ──────────────────────────────

    @Test
    @Order(12)
    @DisplayName("POST /web/cuenta/registro - Debe crear la cuenta y retornar idCuentaClienteWeb, correo y nombre")
    public void registrar_cuentaWeb() throws Exception {
        String json = """
                {
                  "uuidCliente": "%s",
                  "correo": "%s",
                  "password": "%s",
                  "nombre": "Usuario Test HU23"
                }
                """.formatted(uuidCliente, testCorreo, testPassword);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/registro", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "POST /web/cuenta/registro falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.get("idCuentaClienteWeb").asInt() > 0,
                "idCuentaClienteWeb debe ser positivo. Body: " + response.getBody());
        assertEquals(testCorreo, data.get("correo").asText(),
                "El correo retornado no coincide. Body: " + response.getBody());
        System.out.println("[OK] registro cuenta | id=" + data.get("idCuentaClienteWeb").asInt() + " correo=" + testCorreo);
    }

    @Test
    @Order(13)
    @DisplayName("POST /web/cuenta/login - Credenciales correctas → 200 con datos de cuenta y cookies session_token + uuid_cliente (CA1)")
    public void login_credencialesCorrectas() throws Exception {
        String json = """
                {
                  "correo": "%s",
                  "password": "%s",
                  "uuidCliente": "%s"
                }
                """.formatted(testCorreo, testPassword, uuidCliente);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/cuenta/login (correctas) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.get("idCuentaClienteWeb").asInt() > 0,
                "idCuentaClienteWeb debe ser positivo. Body: " + response.getBody());
        assertEquals(testCorreo, data.get("correo").asText(),
                "El correo retornado no coincide. Body: " + response.getBody());

        String loginToken = extraerCookieDeLista(response, "session_token");
        assertNotNull(loginToken, "POST /web/cuenta/login debe emitir session_token. Headers: " + response.getHeaders());
        assertFalse(loginToken.isBlank(), "session_token no debe estar vacío");

        String uuidCookie = extraerCookieDeLista(response, "uuid_cliente");
        assertNotNull(uuidCookie, "POST /web/cuenta/login debe emitir uuid_cliente. Headers: " + response.getHeaders());

        // El login invalida el token anterior del dispositivo y emite uno nuevo.
        // webHeaders debe actualizarse con el token fresco o todos los tests
        // posteriores que lo usen recibirán 401.
        webHeaders = new HttpHeaders();
        webHeaders.setBearerAuth(loginToken);
        webHeaders.setContentType(MediaType.APPLICATION_JSON);
        webHeaders.add("X-Fingerprint", "test-fp-" + UUID.randomUUID());

        System.out.println("[OK] login correcto | id=" + data.get("idCuentaClienteWeb").asInt());
    }

    @Test
    @Order(14)
    @DisplayName("POST /web/cuenta/login - Contraseña incorrecta → 401 con mensaje genérico (CA2: no revela qué falló)")
    public void login_passwordIncorrecto() throws Exception {
        String json = """
                {
                  "correo": "%s",
                  "password": "MalPassword999!"
                }
                """.formatted(testCorreo);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "Se esperaba 401 con contraseña incorrecta. Body: " + response.getBody());
        JsonNode body = mapper.readTree(response.getBody());
        assertEquals("Correo o contraseña incorrectos", body.get("message").asText(),
                "El mensaje de 401 debe ser genérico sin revelar qué campo falló (CA2). Body: " + response.getBody());
        System.out.println("[OK] login password incorrecto → 401 mensaje genérico");
    }

    @Test
    @Order(15)
    @DisplayName("POST /web/cuenta/login - Correo inexistente → 401 con mismo mensaje que password incorrecto (CA2)")
    public void login_correoInexistente() throws Exception {
        String json = """
                {
                  "correo": "noexiste-hu23@testcocinarubi.com",
                  "password": "CualquierPass123!"
                }
                """;

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "Se esperaba 401 con correo inexistente. Body: " + response.getBody());
        JsonNode body = mapper.readTree(response.getBody());
        assertEquals("Correo o contraseña incorrectos", body.get("message").asText(),
                "El mensaje debe ser idéntico al de contraseña incorrecta para no revelar si el correo existe (CA2). Body: " + response.getBody());
        System.out.println("[OK] login correo inexistente → 401 mismo mensaje");
    }

    @Test
    @Order(16)
    @DisplayName("POST /web/cuenta/recuperar-password - Correo inexistente → 200 (CA5: no revelar si el correo existe)")
    public void recuperarPassword_correoInexistente() throws Exception {
        String json = """
                { "correo": "fantasma-hu23@testcocinarubi.com" }
                """;

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/recuperar-password", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/cuenta/recuperar-password (inexistente) no devolvió 200. Body: " + response.getBody());
        System.out.println("[OK] recuperar password correo inexistente → 200");
    }

    @Test
    @Order(17)
    @DisplayName("POST /web/cuenta/recuperar-password - Correo existente → mismo 200 que si no existiera (CA5: sin fuga de información)")
    public void recuperarPassword_correoExistente() throws Exception {
        String json = """
                { "correo": "%s" }
                """.formatted(testCorreo);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/recuperar-password", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/cuenta/recuperar-password (existente) no devolvió 200. Body: " + response.getBody());
        System.out.println("[OK] recuperar password correo existente → 200 (idéntico al inexistente)");
    }

    // ── HU22: snapshot del invitado y restauración cross-device ───────────────
    //
    // Estos tests usan su propia cuenta (no la compartida de HU23) porque la
    // registran con snapshot: reusar la otra ensuciaría los tests de login.

    private final String snapshotCorreo =
            "snap-" + UUID.randomUUID().toString().substring(0, 8) + "@testcocinarubi.com";
    private final String snapshotUuidRegistro = "web-snap-" + UUID.randomUUID().toString().substring(0, 8);
    private static final String CARRITO_JSON =
            "{\"items\":[{\"itemId\":\"it-1\",\"id\":\"7\",\"cantidad\":2,\"complementos\":{\"3\":1}}],\"ofertas\":[]}";

    @Test
    @Order(18)
    @DisplayName("POST /web/cuenta/registro - Guarda teléfono, dirección y carrito del invitado y los devuelve (HU22 CA3)")
    public void registro_guardaSnapshotDelInvitado() throws Exception {
        String json = """
                {
                  "uuidCliente": "%s",
                  "correo": "%s",
                  "password": "%s",
                  "nombre": "Usuario Snapshot",
                  "telefono": "9611234567",
                  "direccion": "Calle Falsa 123, Tuxtla",
                  "carritoActivo": %s
                }
                """.formatted(snapshotUuidRegistro, snapshotCorreo, testPassword,
                mapper.writeValueAsString(CARRITO_JSON));

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/registro", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "POST /web/cuenta/registro con snapshot falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertEquals("9611234567", data.get("telefono").asText(),
                "El registro debe devolver el teléfono guardado. Body: " + response.getBody());
        assertEquals("Calle Falsa 123, Tuxtla", data.get("direccion").asText(),
                "El registro debe devolver la dirección guardada. Body: " + response.getBody());
        assertEquals(CARRITO_JSON, data.get("carritoActivo").asText(),
                "El carrito debe volver tal cual se mandó, sin reformatear. Body: " + response.getBody());
        System.out.println("[OK] registro con snapshot | correo=" + snapshotCorreo);
    }

    @Test
    @Order(19)
    @DisplayName("POST /web/cuenta/login - Desde otro dispositivo devuelve el snapshot guardado (HU22 CA4)")
    public void login_restauraSnapshotEnOtroDispositivo() throws Exception {
        // uuid distinto al del registro: simula entrar desde otro celular o navegador
        String otroUuid = "web-otro-" + UUID.randomUUID().toString().substring(0, 8);
        String json = """
                {
                  "correo": "%s",
                  "password": "%s",
                  "uuidCliente": "%s"
                }
                """.formatted(snapshotCorreo, testPassword, otroUuid);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/cuenta/login (snapshot) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertEquals("9611234567", data.get("telefono").asText(),
                "El login debe devolver el teléfono del servidor (CA4). Body: " + response.getBody());
        assertEquals("Calle Falsa 123, Tuxtla", data.get("direccion").asText(),
                "El login debe devolver la dirección del servidor (CA4). Body: " + response.getBody());
        assertEquals(CARRITO_JSON, data.get("carritoActivo").asText(),
                "El login debe devolver el carrito guardado (CA4). Body: " + response.getBody());
        System.out.println("[OK] login restaura snapshot desde otro uuid | " + otroUuid);
    }

    @Test
    @Order(20)
    @DisplayName("POST /web/cuenta/login - Cuenta sin snapshot devuelve null, no cadenas vacías (HU22 CA5)")
    public void login_sinSnapshotDevuelveNull() throws Exception {
        // La cuenta de HU23 se registró sin teléfono, dirección ni carrito.
        // El front distingue null ("no hay nada guardado") de "" ("hay un dato vacío"):
        // si volviera "", pisaría los datos locales del invitado con nada.
        String json = """
                {
                  "correo": "%s",
                  "password": "%s",
                  "uuidCliente": "%s"
                }
                """.formatted(testCorreo, testPassword, uuidCliente);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "POST /web/cuenta/login (sin snapshot) falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.get("telefono") == null || data.get("telefono").isNull(),
                "Sin snapshot, telefono debe ser null. Body: " + response.getBody());
        assertTrue(data.get("direccion") == null || data.get("direccion").isNull(),
                "Sin snapshot, direccion debe ser null. Body: " + response.getBody());
        assertTrue(data.get("carritoActivo") == null || data.get("carritoActivo").isNull(),
                "Sin snapshot, carritoActivo debe ser null. Body: " + response.getBody());

        // El login rota el token; actualizar webHeaders para que los tests siguientes no reciban 401
        String freshToken = extraerCookieDeLista(response, "session_token");
        if (freshToken != null && !freshToken.isBlank()) {
            webHeaders = new HttpHeaders();
            webHeaders.setBearerAuth(freshToken);
            webHeaders.setContentType(MediaType.APPLICATION_JSON);
            webHeaders.add("X-Fingerprint", "test-fp-" + UUID.randomUUID());
        }
        System.out.println("[OK] login sin snapshot → null en los tres campos");
    }

    @Test
    @Order(21)
    @DisplayName("POST /web/cuenta/registro - Carrito gigante → 400, no error de truncado en la base")
    public void registro_carritoDemasiadoGrande() throws Exception {
        String carritoEnorme = "{\"items\":[" + "\"x\",".repeat(5000) + "\"x\"],\"ofertas\":[]}";
        String json = """
                {
                  "uuidCliente": "%s",
                  "correo": "%s",
                  "password": "%s",
                  "carritoActivo": %s
                }
                """.formatted("web-big-" + UUID.randomUUID().toString().substring(0, 8),
                "big-" + UUID.randomUUID().toString().substring(0, 8) + "@testcocinarubi.com",
                testPassword, mapper.writeValueAsString(carritoEnorme));

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/cuenta/registro", HttpMethod.POST, new HttpEntity<>(json, emptyHeaders), String.class
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),
                "Un carrito por encima del tope debe dar 400, no 500. Body: " + response.getBody());
        System.out.println("[OK] carrito gigante → 400");
    }

    @Test
    @Order(22)
    @DisplayName("POST /web/cuenta/logout - El token deja de servir despues de cerrar sesion (CARD-101)")
    public void logout_invalidaElTokenEnElServidor() throws Exception {
        // Sesion y cuenta propias: este test vence su token a proposito y no debe
        // arrastrar al `sessionToken` compartido que usan los tests anteriores.
        String uuidPropio = UUID.randomUUID().toString();
        String correoPropio = "logout." + System.currentTimeMillis() + "@test.local";

        String sesionJson = """
                {
                  "uuidCliente": "%s",
                  "userAgent": "Mozilla/5.0 Test logout",
                  "screenWidth": 1920,
                  "screenHeight": 1080,
                  "timezone": "America/Merida",
                  "language": "es-MX",
                  "colorDepth": 24,
                  "ipAddress": "127.0.0.1"
                }
                """.formatted(uuidPropio);
        ResponseEntity<String> sesionResp = restTemplate.exchange(
                "/web/sesion", HttpMethod.POST, new HttpEntity<>(sesionJson, emptyHeaders), String.class);
        assertEquals(HttpStatus.OK, sesionResp.getStatusCode(),
                "No se pudo abrir la sesion previa al logout. Body: " + sesionResp.getBody());

        String registroJson = """
                {
                  "uuidCliente": "%s",
                  "correo": "%s",
                  "password": "%s",
                  "nombre": "QA Logout"
                }
                """.formatted(uuidPropio, correoPropio, testPassword);
        assertEquals(HttpStatus.CREATED, restTemplate.exchange(
                        "/web/cuenta/registro", HttpMethod.POST,
                        new HttpEntity<>(registroJson, emptyHeaders), String.class).getStatusCode(),
                "No se pudo registrar la cuenta previa al logout");

        String loginJson = """
                {
                  "correo": "%s",
                  "password": "%s",
                  "uuidCliente": "%s"
                }
                """.formatted(correoPropio, testPassword, uuidPropio);
        ResponseEntity<String> loginResp = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(loginJson, emptyHeaders), String.class);
        assertEquals(HttpStatus.OK, loginResp.getStatusCode(),
                "El login previo al logout fallo. Body: " + loginResp.getBody());
        String token = extraerCookieDeLista(loginResp, "session_token");
        assertNotNull(token, "El login debe emitir session_token. Headers: " + loginResp.getHeaders());

        HttpHeaders conToken = new HttpHeaders();
        conToken.setBearerAuth(token);
        conToken.setContentType(MediaType.APPLICATION_JSON);
        conToken.add("X-Fingerprint", "test-fp-logout");

        assertEquals(HttpStatus.OK, restTemplate.exchange(
                        "/web/pedidos", HttpMethod.GET, new HttpEntity<>(conToken), String.class).getStatusCode(),
                "El token recien emitido deberia servir antes del logout");

        assertEquals(HttpStatus.OK, restTemplate.exchange(
                        "/web/cuenta/logout", HttpMethod.POST, new HttpEntity<>(conToken), String.class).getStatusCode(),
                "El logout debe responder 200");

        // El corazon de la card: antes de este fix seguia dando 200 porque el logout
        // solo expiraba la cookie y dejaba el token vivo sus 7 dias en la base.
        ResponseEntity<String> despues = restTemplate.exchange(
                "/web/pedidos", HttpMethod.GET, new HttpEntity<>(conToken), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, despues.getStatusCode(),
                "El token debe quedar invalidado tras el logout. Body: " + despues.getBody());

        // El mismo token por cookie tambien debe quedar muerto. El codigo de extraccion
        // es compartido, pero sin esta asercion un refactor que rompiera solo la rama de
        // la cookie pasaria inadvertido, y la cookie es justo como lo manda el navegador.
        HttpHeaders conCookie = new HttpHeaders();
        conCookie.add(HttpHeaders.COOKIE, "session_token=" + token);
        conCookie.add("X-Fingerprint", "test-fp-logout");
        ResponseEntity<String> porCookie = restTemplate.exchange(
                "/web/pedidos", HttpMethod.GET, new HttpEntity<>(conCookie), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, porCookie.getStatusCode(),
                "El token invalidado tampoco debe servir por cookie. Body: " + porCookie.getBody());

        // Idempotente: el front puede cerrar sesion sin cookie vigente.
        assertEquals(HttpStatus.OK, restTemplate.exchange(
                        "/web/cuenta/logout", HttpMethod.POST, new HttpEntity<>(emptyHeaders), String.class).getStatusCode(),
                "El logout sin token debe seguir respondiendo 200");

        // El invitado no queda bloqueado: la misma uuid vuelve a obtener token nuevo.
        ResponseEntity<String> renovada = restTemplate.exchange(
                "/web/sesion", HttpMethod.POST, new HttpEntity<>(sesionJson, emptyHeaders), String.class);
        assertEquals(HttpStatus.OK, renovada.getStatusCode(),
                "Tras el logout, /web/sesion debe volver a emitir sesion. Body: " + renovada.getBody());
        String tokenNuevo = extraerCookieDeLista(renovada, "session_token");
        assertNotNull(tokenNuevo, "Tras el logout, /web/sesion debe emitir un token nuevo");
        assertNotEquals(token, tokenNuevo, "El token nuevo no puede ser el mismo que se invalido");
        // Y por ultimo el re-login, que va despues de la comprobacion de arriba a
        // proposito: `sesion()` solo reemite cuando el token esta vencido, asi que un
        // login previo le habria devuelto un token vigente y el assert anterior fallaria
        // por premisa falsa, no por el bug.
        ResponseEntity<String> reLogin = restTemplate.exchange(
                "/web/cuenta/login", HttpMethod.POST, new HttpEntity<>(loginJson, emptyHeaders), String.class);
        assertEquals(HttpStatus.OK, reLogin.getStatusCode(),
                "Tras el logout se debe poder volver a iniciar sesion. Body: " + reLogin.getBody());
        String tokenReLogin = extraerCookieDeLista(reLogin, "session_token");
        assertNotNull(tokenReLogin, "El re-login debe emitir un session_token nuevo");
        assertNotEquals(token, tokenReLogin, "El re-login no puede reusar el token invalidado");

        System.out.println("[OK] logout invalida el token y la sesion se puede reabrir");
    }

    @Test
    @Order(23)
    @DisplayName("GET /web/pedidos?size=100 - Dispositivo anonimo recibe maximo 5 elementos (CARD-101)")
    public void ultimosPedidos_anonimo_sizeCapadoA5() throws Exception {
        // UUID fresco sin cuenta registrada — entra por la rama anonima del service
        String uuidAnonimo = UUID.randomUUID().toString();
        String sesionJson = """
                {
                  "uuidCliente": "%s",
                  "userAgent": "Mozilla/5.0 Test anonimo",
                  "screenWidth": 1280,
                  "screenHeight": 800,
                  "timezone": "America/Merida",
                  "language": "es-MX",
                  "colorDepth": 24,
                  "ipAddress": "127.0.0.1"
                }
                """.formatted(uuidAnonimo);
        ResponseEntity<String> sesionResp = restTemplate.exchange(
                "/web/sesion", HttpMethod.POST, new HttpEntity<>(sesionJson, emptyHeaders), String.class);
        assertEquals(HttpStatus.OK, sesionResp.getStatusCode(),
                "Sesion anonima fallida. Body: " + sesionResp.getBody());

        String token = extraerCookieDeLista(sesionResp, "session_token");
        assertNotNull(token, "POST /web/sesion debe emitir session_token");

        HttpHeaders headersAnonimo = new HttpHeaders();
        headersAnonimo.setBearerAuth(token);
        headersAnonimo.add("X-Fingerprint", "test-fp-anonimo-cap");

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos?size=100", HttpMethod.GET, new HttpEntity<>(headersAnonimo), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/pedidos debe responder 200. Body: " + response.getBody());

        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no esta en la respuesta: " + response.getBody());
        int sizeEfectivo = data.get("size").asInt(-1);
        // El backend debe haber capado el pageable a MAX_SIZE_ANONIMO=5 sin importar ?size=100
        assertTrue(sizeEfectivo <= 5,
                "Un dispositivo anonimo no puede recibir mas de 5 registros por pagina. size=" + sizeEfectivo);

        System.out.println("[OK] anonimo con size=100 recibio size=" + sizeEfectivo + " (cap=5)");
    }

    @Test
    @Order(24)
    @DisplayName("GET /web/pedidos?size=100 - Cliente con cuenta puede pedir hasta 100 (CARD-101)")
    public void ultimosPedidos_conCuenta_puedeUsarSize100() throws Exception {
        // webHeaders pertenece al uuidCliente que hizo login en @Order(13),
        // por lo que ya tiene cuenta vinculada y debe entrar por la rama con cuenta.
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos?size=100", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/pedidos debe responder 200. Body: " + response.getBody());

        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no esta en la respuesta: " + response.getBody());
        int sizeEfectivo = data.get("size").asInt(-1);
        // El cap de 5 NO debe aplicar a usuarios con cuenta; size=100 debe pasar intacto
        assertEquals(100, sizeEfectivo,
                "Un cliente con cuenta debe poder solicitar size=100 sin que se cape. size=" + sizeEfectivo);

        System.out.println("[OK] cliente con cuenta recibio size=" + sizeEfectivo + " sin cap");
    }

    @Test
    @Order(25)
    @DisplayName("GET /web/pedidos?size=0 y size=-1 - @Min(1) debe responder 400 (CARD-101)")
    public void ultimosPedidos_sizeInvalido_responde400() {
        // Protege contra regresion: si @Min(1) se elimina del controlador,
        // size=0 llegaria al service y Math.min(0, 5) pasaria 0 al repository,
        // que podria lanzar una excepcion opaca o devolver una pagina vacia sin aviso.
        ResponseEntity<String> resp0 = restTemplate.exchange(
                "/web/pedidos?size=0", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, resp0.getStatusCode(),
                "?size=0 debe rechazarse con 400 por @Min(1). Body: " + resp0.getBody());

        ResponseEntity<String> respNeg = restTemplate.exchange(
                "/web/pedidos?size=-1", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, respNeg.getStatusCode(),
                "?size=-1 debe rechazarse con 400 por @Min(1). Body: " + respNeg.getBody());

        System.out.println("[OK] size=0 y size=-1 reciben 400");
    }

    @Test
    @Order(26)
    @DisplayName("POST /web/pedidos - comida con complementos:[] retorna 201 — canal WEB (CA3 card-114)")
    public void crearPedido_web_comidaSinComplementos_retorna201() throws Exception {
        // Junta 22-dic: no seleccionar complementos es válido también en el canal WEB.
        // El canal WEB calcula el precio desde el catálogo, no desde precioUnitario.
        String json = """
                {
                  "metodoPagoPrincipal": "EFECTIVO",
                  "tipoPedido": "PICK_UP",
                  "pedidoCreadoDesde": "WEB",
                  "pagoClientePrincipal": 90.00,
                  "uuidCliente": "%s",
                  "nombreCliente": "Cliente Web Test Sin Complementos",
                  "comidas": [
                    {"idComida": %d, "tamanoPorcion": "ENTERA", "complementos": []}
                  ],
                  "desayunos": [], "basicos": [], "productosCocina": [], "combos": [],
                  "saltarConfirmacion": true
                }
                """.formatted(uuidCliente, testComidaId);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/pedidos", HttpMethod.POST, new HttpEntity<>(json, webHeaders), String.class);

        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "POST /web/pedidos con comida + complementos:[] falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        int pedidoId = data.get("idPedido").asInt();
        assertTrue(pedidoId > 0, "idPedido inválido. Body: " + response.getBody());
        // Auto-limpia: este test crea su propio pedido y lo elimina al terminar
        restTemplate.exchange("/pedido/" + pedidoId, HttpMethod.DELETE, new HttpEntity<>(adminHeaders), String.class);
        System.out.println("[OK] ST-CARD114 canal WEB complementos:[] → 201 | id=" + pedidoId);
    }

    // ── CARD-134: carrito web antes del checkout MP (Fase 3) ──────────────────

    private static final String CARRITO_MP_JSON =
            "{\"items\":[{\"id\":\"7\",\"cantidad\":1}],\"ofertas\":[],\"metodoPago\":\"MERCADO_PAGO\"}";

    @Test
    @Order(27)
    @DisplayName("PATCH /web/carrito - Con token válido guarda el carrito y responde 200 (CARD-134)")
    public void carrito_patch_conToken_guardaCarrito() throws Exception {
        String json = """
                { "carrito": %s }
                """.formatted(mapper.writeValueAsString(CARRITO_MP_JSON));

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.PATCH, new HttpEntity<>(json, webHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "PATCH /web/carrito falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.get("carritoGuardado").asBoolean(),
                "carritoGuardado debe ser true. Body: " + response.getBody());
        System.out.println("[OK] PATCH /web/carrito guarda el carrito");
    }

    @Test
    @Order(28)
    @DisplayName("GET /web/carrito - Con token válido devuelve el carrito guardado (CARD-134)")
    public void carrito_get_conToken_devuelveCarritoGuardado() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/carrito falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertEquals(CARRITO_MP_JSON, data.get("carrito").asText(),
                "El carrito debe volver tal cual se guardo, sin reformatear. Body: " + response.getBody());
        System.out.println("[OK] GET /web/carrito recupera el carrito guardado");
    }

    @Test
    @Order(29)
    @DisplayName("DELETE /web/carrito - Con token válido limpia el carrito y responde 204 (CARD-134)")
    public void carrito_delete_conToken_eliminaCarrito() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.DELETE, new HttpEntity<>(webHeaders), String.class);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode(),
                "DELETE /web/carrito debe responder 204. Body: " + response.getBody());
        System.out.println("[OK] DELETE /web/carrito limpia el carrito");
    }

    @Test
    @Order(30)
    @DisplayName("GET /web/carrito - Tras DELETE el carrito vuelve a null (CARD-134)")
    public void carrito_get_conToken_despuesDeDelete_devuelveNull() throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/carrito tras DELETE falló. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no está en la respuesta: " + response.getBody());
        assertTrue(data.get("carrito") == null || data.get("carrito").isNull(),
                "El carrito debe ser null tras DELETE. Body: " + response.getBody());
        System.out.println("[OK] GET /web/carrito tras DELETE → carrito=null");
    }

    @Test
    @Order(31)
    @DisplayName("PATCH /web/carrito - Sin token debe responder 401 (CARD-134)")
    public void carrito_patch_sinToken_retorna401() {
        String json = """
                { "carrito": "{\\"items\\":[]}" }
                """;

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.PATCH, new HttpEntity<>(json, emptyHeaders), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "PATCH /web/carrito sin token debe responder 401. Body: " + response.getBody());
        System.out.println("[OK] PATCH /web/carrito sin token → 401");
    }

    @Test
    @Order(32)
    @DisplayName("PATCH /web/carrito - Carrito gigante → 400 por tope de 15000 chars (CARD-134)")
    public void carrito_patch_demasiadoGrande_retorna400() throws Exception {
        // 15001 chars de 'x' + wrapping: supera el @Size(max=15000)
        String carritoEnorme = "\"" + "x".repeat(15001) + "\"";
        String json = """
                { "carrito": %s }
                """.formatted(carritoEnorme);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.PATCH, new HttpEntity<>(json, webHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),
                "Un carrito por encima del tope debe dar 400, no 500. Body: " + response.getBody());
        System.out.println("[OK] PATCH /web/carrito con payload > 15000 chars → 400");
    }

    @Test
    @Order(33)
    @DisplayName("GET /web/carrito - Sin token debe responder 401 (CARD-134)")
    public void carrito_get_sinToken_retorna401() {
        // El filtro cubre PATCH/GET/DELETE por igual; sin este test un refactor que
        // retire la ruta solo para GET no dispara regresion.
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.GET, new HttpEntity<>(emptyHeaders), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "GET /web/carrito sin token debe responder 401. Body: " + response.getBody());
        System.out.println("[OK] GET /web/carrito sin token → 401");
    }

    @Test
    @Order(34)
    @DisplayName("DELETE /web/carrito - Sin token debe responder 401 (CARD-134)")
    public void carrito_delete_sinToken_retorna401() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/carrito", HttpMethod.DELETE, new HttpEntity<>(emptyHeaders), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "DELETE /web/carrito sin token debe responder 401. Body: " + response.getBody());
        System.out.println("[OK] DELETE /web/carrito sin token → 401");
    }

    // ── CARD-135: checkout MP desde carrito (MP Fase 3) ───────────────────────

    private static final String CARRITO_MP_CHECKOUT_JSON =
            "{\"items\":[{\"id\":\"7\",\"cantidad\":1}],\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":150.00}";

    @Test
    @Order(36)
    @DisplayName("POST /web/checkout/mercadopago - Carrito valido → 201 con preferenceId no nulo (CARD-135)")
    public void checkoutMp_conCarritoGuardado_retorna201() throws Exception {
        // Sin access token (CI sin MP_ACCESS_TOKEN) MP responde 403 y el backend 502: ese
        // escenario esta cubierto por otro test. Aqui validamos el happy path, que solo
        // tiene sentido corriendo contra credenciales sandbox reales.
        assumeTrue(mpAccessToken != null && !mpAccessToken.isBlank(),
                "MP_ACCESS_TOKEN no configurado: se omite el happy path del checkout MP");

        // Guarda el carrito con metodoPagoPrincipal=MERCADO_PAGO
        String patchJson = "{ \"carrito\": " + mapper.writeValueAsString(CARRITO_MP_CHECKOUT_JSON) + " }";
        ResponseEntity<String> patch = restTemplate.exchange(
                "/web/carrito", HttpMethod.PATCH, new HttpEntity<>(patchJson, webHeaders), String.class);
        assertEquals(HttpStatus.OK, patch.getStatusCode(),
                "El PATCH previo al checkout fallo. Body: " + patch.getBody());

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/mercadopago", HttpMethod.POST, new HttpEntity<>(null, webHeaders), String.class);

        // Verifica el contrato del endpoint, no el dominio del initPoint: el host real
        // depende del access_token configurado (sandbox vs prod). Cuando no hay credenciales
        // el test queda saltado por el assumeTrue de arriba, asi que llegar aqui garantiza
        // que las credenciales sandbox estan cargadas.
        assertEquals(HttpStatus.CREATED, response.getStatusCode(),
                "POST /web/checkout/mercadopago fallo. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertNotNull(data, "El campo 'data' no esta en la respuesta: " + response.getBody());
        assertNotNull(data.get("preferenceId"),
                "La preference debe traer preferenceId. Body: " + response.getBody());
        assertFalse(data.get("preferenceId").asText().isBlank(),
                "preferenceId no puede estar vacio. Body: " + response.getBody());
        System.out.println("[OK] POST /web/checkout/mercadopago con carrito valido → 201");
    }

    @Test
    @Order(37)
    @DisplayName("POST /web/checkout/mercadopago - Sin carrito activo → 400 (CARD-135)")
    public void checkoutMp_sinCarrito_retorna400() throws Exception {
        // Limpia el carrito asegurando que esta null
        restTemplate.exchange("/web/carrito", HttpMethod.DELETE, new HttpEntity<>(webHeaders), String.class);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/mercadopago", HttpMethod.POST, new HttpEntity<>(null, webHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(),
                "Sin carrito activo el checkout debe fallar con 400. Body: " + response.getBody());
        System.out.println("[OK] POST /web/checkout/mercadopago sin carrito → 400");
    }

    @Test
    @Order(38)
    @DisplayName("POST /web/checkout/mercadopago - Carrito con metodo EFECTIVO → 422 (CARD-135)")
    public void checkoutMp_metodoNoEsMP_retorna422() throws Exception {
        // El carrito indica EFECTIVO: el endpoint MP no aplica.
        String carritoEfectivo =
                "{\"items\":[{\"id\":\"7\",\"cantidad\":1}],\"metodoPagoPrincipal\":\"EFECTIVO\",\"precioFinalOrden\":100.00}";
        String patchJson = """
                { "carrito": %s }
                """.formatted(mapper.writeValueAsString(carritoEfectivo));
        restTemplate.exchange("/web/carrito", HttpMethod.PATCH,
                new HttpEntity<>(patchJson, webHeaders), String.class);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/mercadopago", HttpMethod.POST, new HttpEntity<>(null, webHeaders), String.class);

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, response.getStatusCode(),
                "Carrito con metodo distinto a MP debe dar 422. Body: " + response.getBody());
        System.out.println("[OK] POST /web/checkout/mercadopago con metodo EFECTIVO → 422");
    }

    @Test
    @Order(39)
    @DisplayName("POST /web/checkout/mercadopago - Sin token → 401 (CARD-135)")
    public void checkoutMp_sinToken_retorna401() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/mercadopago", HttpMethod.POST, new HttpEntity<>(null, emptyHeaders), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "POST /web/checkout/mercadopago sin token → 401. Body: " + response.getBody());
        System.out.println("[OK] POST /web/checkout/mercadopago sin token → 401");
    }

    // ── CARD-137: estado del checkout de carrito (MP Fase 3) ──────────────────

    @Test
    @Order(40)
    @DisplayName("GET /web/checkout/estado - Sin carrito activo → expirado (CARD-137)")
    public void estadoCheckout_sinCarrito_devuelveExpirado() throws Exception {
        // Asegura que no haya carrito remanente de tests anteriores
        restTemplate.exchange("/web/carrito", HttpMethod.DELETE, new HttpEntity<>(webHeaders), String.class);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/estado", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/checkout/estado debe responder 200 siempre. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertEquals("expirado", data.get("estado").asText(),
                "Sin carrito ni pedido el estado es expirado. Body: " + response.getBody());
        assertTrue(data.get("idPedido") == null || data.get("idPedido").isNull(),
                "En expirado no hay idPedido. Body: " + response.getBody());
        System.out.println("[OK] GET /web/checkout/estado sin carrito → expirado");
    }

    @Test
    @Order(41)
    @DisplayName("GET /web/checkout/estado - Con carrito activo → pendiente (CARD-137)")
    public void estadoCheckout_conCarritoActivo_devuelvePendiente() throws Exception {
        String patchJson = "{ \"carrito\": " + mapper.writeValueAsString(CARRITO_MP_CHECKOUT_JSON) + " }";
        restTemplate.exchange("/web/carrito", HttpMethod.PATCH,
                new HttpEntity<>(patchJson, webHeaders), String.class);

        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/estado", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(),
                "GET /web/checkout/estado con carrito activo debe responder 200. Body: " + response.getBody());
        JsonNode data = mapper.readTree(response.getBody()).get("data");
        assertEquals("pendiente", data.get("estado").asText(),
                "Con carrito activo y sin webhook el estado es pendiente. Body: " + response.getBody());
        System.out.println("[OK] GET /web/checkout/estado con carrito → pendiente");
    }

    @Test
    @Order(42)
    @DisplayName("GET /web/checkout/estado - Sin token → 401 (CARD-137)")
    public void estadoCheckout_sinToken_retorna401() {
        ResponseEntity<String> response = restTemplate.exchange(
                "/web/checkout/estado", HttpMethod.GET, new HttpEntity<>(emptyHeaders), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode(),
                "GET /web/checkout/estado sin token → 401. Body: " + response.getBody());
        System.out.println("[OK] GET /web/checkout/estado sin token → 401");
    }

    @Test
    @Order(43)
    @DisplayName("GET /web/checkout/estado - Con carrito_ultimo_id_pedido → creado + idPedido (CARD-137)")
    public void estadoCheckout_conUltimoIdPedido_devuelveCreado() throws Exception {
        // Simula el estado post-webhook: el polling no ejerce el webhook aqui
        // (eso vive en MercadoPagoServiceTest de CARD-136); seteamos directo la
        // columna con el repositorio para anclar el branch "creado" del endpoint.
        com.cocinarubi.domain.entity.Cliente cliente = clienteRepositoryForTest
                .findByUuidCliente(uuidCliente)
                .orElseThrow(() -> new AssertionError("Cliente de pruebas no encontrado"));
        cliente.setCarritoActivo(null);
        cliente.setCarritoUltimoIdPedido(777L);
        clienteRepositoryForTest.save(cliente);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    "/web/checkout/estado", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
            assertEquals(HttpStatus.OK, response.getStatusCode(),
                    "GET /web/checkout/estado con idPedido debe responder 200. Body: " + response.getBody());
            JsonNode data = mapper.readTree(response.getBody()).get("data");
            assertEquals("creado", data.get("estado").asText(),
                    "Con carrito_ultimo_id_pedido el estado es creado. Body: " + response.getBody());
            assertEquals(777L, data.get("idPedido").asLong(),
                    "idPedido debe venir con el valor escrito por el webhook. Body: " + response.getBody());
            System.out.println("[OK] GET /web/checkout/estado con idPedido → creado");
        } finally {
            cliente.setCarritoUltimoIdPedido(null);
            clienteRepositoryForTest.save(cliente);
        }
    }

    @Test
    @Order(35)
    @DisplayName("DELETE /web/carrito - Doble DELETE es idempotente y devuelve 204 las dos veces (CARD-134)")
    public void carrito_delete_idempotente() throws Exception {
        // La HU exige "no debe hacer save redundante" si el carrito ya es null.
        // El primer DELETE deja carrito=null; el segundo debe reconocer el estado
        // y volver 204 sin lanzar excepcion ni tocar la BD (contrato de negocio).
        ResponseEntity<String> primero = restTemplate.exchange(
                "/web/carrito", HttpMethod.DELETE, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.NO_CONTENT, primero.getStatusCode(),
                "El primer DELETE debe devolver 204. Body: " + primero.getBody());

        ResponseEntity<String> segundo = restTemplate.exchange(
                "/web/carrito", HttpMethod.DELETE, new HttpEntity<>(webHeaders), String.class);
        assertEquals(HttpStatus.NO_CONTENT, segundo.getStatusCode(),
                "El segundo DELETE sobre carrito ya null tambien debe devolver 204, no 404 ni 500. Body: " + segundo.getBody());

        // Confirmacion de estado: el GET sigue devolviendo null
        ResponseEntity<String> get = restTemplate.exchange(
                "/web/carrito", HttpMethod.GET, new HttpEntity<>(webHeaders), String.class);
        JsonNode data = mapper.readTree(get.getBody()).get("data");
        assertTrue(data.get("carrito") == null || data.get("carrito").isNull(),
                "Tras dos DELETEs el carrito debe seguir siendo null. Body: " + get.getBody());
        System.out.println("[OK] DELETE idempotente: dos DELETEs seguidos → 204/204");
    }
}
