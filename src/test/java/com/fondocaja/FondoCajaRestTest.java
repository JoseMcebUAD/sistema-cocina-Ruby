package com.fondocaja;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.cocinarubi.dao.FondoCajaRepository;
import com.cocinarubi.presentation.security.JwtService;
import com.cocinarubi.presentation.security.UsuarioDetailsService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.security.core.userdetails.UserDetails;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de integración para el fondo inicial de caja.
 * Capa: Integración — levanta contexto Spring completo contra DB real.
 * Los tests corren en orden: el fondo creado en CA1 se reutiliza en CA2 y CA5.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, classes = com.cocinarubi.Application.class)
public class FondoCajaRestTest {

    @Autowired private JwtService jwtService;
    @Autowired private UsuarioDetailsService usuarioDetailsService;
    @Autowired private TestRestTemplate restTemplate;
    @Autowired private FondoCajaRepository fondoCajaRepository;

    private HttpHeaders jefaHeaders;
    private HttpHeaders cocinaHeaders;
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    // Fecha futura para no colisionar con datos existentes
    private final String FECHA_TEST = LocalDate.now().plusDays(30).toString();

    @BeforeAll
    void setUp() {
        UserDetails jefa = usuarioDetailsService.loadUserByUsername("rubi");
        jefaHeaders = new HttpHeaders();
        jefaHeaders.setBearerAuth(jwtService.generarToken(jefa));
        jefaHeaders.setContentType(MediaType.APPLICATION_JSON);

        UserDetails cocina = usuarioDetailsService.loadUserByUsername("ana");
        cocinaHeaders = new HttpHeaders();
        cocinaHeaders.setBearerAuth(jwtService.generarToken(cocina));
        cocinaHeaders.setContentType(MediaType.APPLICATION_JSON);

        // Limpia registros que puedan haber quedado de ejecuciones previas
        fondoCajaRepository.findByFecha(LocalDate.parse(FECHA_TEST))
                .ifPresent(fondoCajaRepository::delete);
        fondoCajaRepository.findByFecha(LocalDate.now().plusDays(60))
                .ifPresent(fondoCajaRepository::delete);
        fondoCajaRepository.findByFecha(LocalDate.now().plusDays(90))
                .ifPresent(fondoCajaRepository::delete);
    }

    @Test
    @Order(1)
    @DisplayName("CA5 — GET fondo sin registro devuelve 200 con registrado=false y monto=semilla")
    void obtenerFondo_sinRegistro_retorna200ConRegistradoFalse() throws Exception {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=" + FECHA_TEST, HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertFalse(data.get("registrado").asBoolean(), "Debe ser false si no se registró");
        assertNotNull(data.get("monto"), "Debe devolver la semilla como monto sugerido");
        System.out.println("[OK] CA5 sin registro → registrado=false monto=" + data.get("monto").asText());
    }

    @Test
    @Order(2)
    @DisplayName("CA1 — POST fondo nuevo devuelve 201 con registrado=true")
    void registrarFondo_nuevo_retorna201() throws Exception {
        String body = """
                {"fecha": "%s", "monto": 200.00}
                """.formatted(FECHA_TEST);

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.POST,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertTrue(data.get("registrado").asBoolean());
        assertEquals(0, new BigDecimal("200.00").compareTo(data.get("monto").decimalValue()));
        System.out.println("[OK] CA1 POST → id=" + data.get("idFondoCaja").asInt() + " monto=" + data.get("monto").asText());
    }

    @Test
    @Order(3)
    @DisplayName("CA2 — PUT mismo día devuelve 200 (edición permitida)")
    void actualizarFondo_mismoDia_retorna200() throws Exception {
        String body = """
                {"fecha": "%s", "monto": 350.00}
                """.formatted(FECHA_TEST);

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.PUT,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertEquals(0, new BigDecimal("350.00").compareTo(data.get("monto").decimalValue()));
        assertTrue(data.get("registrado").asBoolean());
        System.out.println("[OK] CA2 PUT mismo día → monto=" + data.get("monto").asText());
    }

    @Test
    @Order(4)
    @DisplayName("CA5 — GET fondo con registro devuelve 200 con registrado=true y monto correcto")
    void obtenerFondo_conRegistro_retorna200ConDatos() throws Exception {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=" + FECHA_TEST, HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertTrue(data.get("registrado").asBoolean());
        assertEquals(0, new BigDecimal("350.00").compareTo(data.get("monto").decimalValue()));
        System.out.println("[OK] CA5 con registro → registrado=true monto=" + data.get("monto").asText());
    }

    @Test
    @Order(5)
    @DisplayName("CA4 — GET semilla devuelve 200 con monto > 0")
    void obtenerSemilla_retorna200() throws Exception {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja/semilla", HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertTrue(data.get("monto").asDouble() > 0, "La semilla debe ser positiva");
        System.out.println("[OK] CA4 GET semilla → monto=" + data.get("monto").asText());
    }

    @Test
    @Order(6)
    @DisplayName("CA4 — PUT semilla actualiza sin afectar fondos existentes")
    void actualizarSemilla_retorna200YNoAfectaFondos() throws Exception {
        String body = """
                {"monto": 200.00}
                """;

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja/semilla", HttpMethod.PUT,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertEquals(0, new BigDecimal("200.00").compareTo(data.get("monto").decimalValue()));

        // El fondo del día de test sigue con su monto original
        ResponseEntity<String> fondoRes = restTemplate.exchange(
                "/fondo-caja?fecha=" + FECHA_TEST, HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);
        JsonNode fondo = mapper.readTree(fondoRes.getBody()).get("data");
        assertEquals(0, new BigDecimal("350.00").compareTo(fondo.get("monto").decimalValue()),
                "El fondo existente no debe cambiar");
        System.out.println("[OK] CA4 PUT semilla → nueva semilla=200, fondo previo intacto=350");

        // Restaurar semilla a 150 para no afectar otros tests
        restTemplate.exchange("/fondo-caja/semilla", HttpMethod.PUT,
                new HttpEntity<>("{\"monto\": 150.00}", jefaHeaders), String.class);
    }

    @Test
    @Order(7)
    @DisplayName("CA6 — sin token devuelve 401")
    void sinToken_retorna401() {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=" + FECHA_TEST, HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), String.class);
        assertEquals(HttpStatus.UNAUTHORIZED, res.getStatusCode());
        System.out.println("[OK] CA6 sin token → 401");
    }

    @Test
    @Order(8)
    @DisplayName("CA6 — rol COCINA devuelve 403")
    void rolCocina_retorna403() {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=" + FECHA_TEST, HttpMethod.GET,
                new HttpEntity<>(cocinaHeaders), String.class);
        assertEquals(HttpStatus.FORBIDDEN, res.getStatusCode());
        System.out.println("[OK] CA6 rol COCINA → 403");
    }

    @Test
    @Order(9)
    @DisplayName("Validación — monto negativo en POST devuelve 400")
    void registrarFondo_montoNegativo_retorna400() throws Exception {
        String body = """
                {"fecha": "%s", "monto": -50.00}
                """.formatted(LocalDate.now().plusDays(60));

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.POST,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        System.out.println("[OK] monto negativo → 400");
    }

    @Test
    @Order(10)
    @DisplayName("Validación — monto cero en POST devuelve 400")
    void registrarFondo_montoCero_retorna400() throws Exception {
        String body = """
                {"fecha": "%s", "monto": 0}
                """.formatted(LocalDate.now().plusDays(60));

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.POST,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        System.out.println("[OK] monto cero → 400");
    }

    @Test
    @Order(11)
    @DisplayName("Validación — GET sin parámetro fecha devuelve 400")
    void obtenerFondo_sinFecha_retorna400() {
        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        System.out.println("[OK] GET sin fecha → 400");
    }

    @Test
    @Order(12)
    @DisplayName("POST sobre fecha existente se comporta como upsert (actualiza el monto)")
    void registrarFondo_sobreFechaExistente_actualizaMonto() throws Exception {
        // La fecha FECHA_TEST ya tiene un fondo de 350.00 registrado en CA2
        String body = """
                {"fecha": "%s", "monto": 500.00}
                """.formatted(FECHA_TEST);

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja", HttpMethod.POST,
                new HttpEntity<>(body, jefaHeaders), String.class);

        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertEquals(0, new BigDecimal("500.00").compareTo(data.get("monto").decimalValue()));
        assertTrue(data.get("registrado").asBoolean());
        System.out.println("[OK] POST upsert sobre existente → monto=" + data.get("monto").asText());
    }

    @Test
    @Order(13)
    @DisplayName("CA3 — sin registro hoy pero con fondo anterior retorna el último monto con registrado=false")
    void obtenerFondo_sinRegistroHoy_retornaFondoDiaAnterior() throws Exception {
        LocalDate fechaAnterior = LocalDate.now().plusDays(90);
        LocalDate fechaConsulta = fechaAnterior.plusDays(1);

        restTemplate.exchange("/fondo-caja", HttpMethod.POST,
                new HttpEntity<>("""
                        {"fecha": "%s", "monto": 777.00}
                        """.formatted(fechaAnterior), jefaHeaders), String.class);

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=" + fechaConsulta, HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertFalse(data.get("registrado").asBoolean(), "El día consultado no tiene fondo registrado");
        assertEquals(0, new BigDecimal("777.00").compareTo(data.get("monto").decimalValue()),
                "Debe retornar el monto del día anterior más próximo");
        assertTrue(data.get("idFondoCaja").isNull(), "idFondoCaja debe ser null: el fondo del día no existe aún");
        assertEquals(fechaConsulta.toString(), data.get("fecha").asText(),
                "fecha en el response debe ser la consultada, no la del fondo anterior");
        System.out.println("[OK] CA3 día anterior → monto=777.00 registrado=false fecha=" + data.get("fecha").asText());
    }

    @Test
    @Order(14)
    @DisplayName("CA3 (fallback) — sin fondo en ningún día anterior retorna la semilla con registrado=false")
    void obtenerFondo_sinRegistroNiDiasAnteriores_retornaSemilla() throws Exception {
        // 2025-01-01 es anterior al inicio del sistema — garantiza que no hay fondo previo
        ResponseEntity<String> semiRes = restTemplate.exchange(
                "/fondo-caja/semilla", HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);
        BigDecimal semilla = mapper.readTree(semiRes.getBody()).get("data").get("monto").decimalValue();

        ResponseEntity<String> res = restTemplate.exchange(
                "/fondo-caja?fecha=2025-01-01", HttpMethod.GET,
                new HttpEntity<>(jefaHeaders), String.class);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        JsonNode data = mapper.readTree(res.getBody()).get("data");
        assertFalse(data.get("registrado").asBoolean());
        assertEquals(0, semilla.compareTo(data.get("monto").decimalValue()),
                "Sin fondos previos debe retornar la semilla");
        assertTrue(data.get("idFondoCaja").isNull(), "idFondoCaja debe ser null cuando no hay registro");
        System.out.println("[OK] CA3 fallback sin días anteriores → monto=semilla=" + data.get("monto").asText());
    }
}
