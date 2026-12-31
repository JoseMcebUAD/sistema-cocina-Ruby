package com.pedido;

import com.cocinarubi.presentation.dto.request.PedidoDomicilioDTO;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Amarra el tope de la dirección de entrega al ancho real de la columna
 * {@code pedido_domicilio.direccion}, VARCHAR(255) (CARD-152).
 *
 * <p>MySQL corre en {@code STRICT_TRANS_TABLES}: no trunca, lanza. Antes del
 * {@code @Size} una dirección más larga hacía fallar el alta con un 500 al
 * confirmar, después de que el cliente llenara todo el formulario. El tope de
 * web no alcanzaba: mobile y cualquier llamada directa al API provocaban el
 * mismo 500, porque un tope solo en el cliente no es una validación.
 *
 * <p>No necesita contexto de Spring ni base: construye el {@code Validator} de
 * bean validation a mano y valida el DTO suelto. Si alguien sube el número del
 * {@code @Size} sin ampliar la columna, o lo quita, esta suite lo dice.
 */
class PedidoDomicilioDTOValidationTest {

    /** Ancho de {@code pedido_domicilio.direccion}. Si cambia en la base, cambia acá. */
    private static final int LARGO_COLUMNA = 255;

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void abrirValidador() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void cerrarValidador() {
        if (factory != null) factory.close();
    }

    /** DTO válido salvo por la dirección, que es lo que cada caso varía. */
    private static PedidoDomicilioDTO conDireccion(String direccion) {
        PedidoDomicilioDTO dto = new PedidoDomicilioDTO();
        dto.setIdRuta(1);
        dto.setDireccion(direccion);
        dto.setTarifa(BigDecimal.valueOf(30));
        return dto;
    }

    private static Set<String> mensajes(PedidoDomicilioDTO dto) {
        return validator.validate(dto).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("Una dirección de exactamente 255 caracteres es válida (el tope es inclusivo)")
    void direccionEnElTopeExacto_esValida() {
        Set<String> errores = mensajes(conDireccion("A".repeat(LARGO_COLUMNA)));
        assertTrue(errores.isEmpty(), "No debería haber errores, y hubo: " + errores);
    }

    @Test
    @DisplayName("Un caracter de más ya es inválido, y el mensaje nombra el tope")
    void direccionUnCaracterMasAllaDelTope_esInvalida() {
        Set<String> errores = mensajes(conDireccion("A".repeat(LARGO_COLUMNA + 1)));
        assertEquals(1, errores.size(), "Se esperaba un solo error, y hubo: " + errores);
        String unico = errores.iterator().next();
        assertTrue(unico.startsWith("direccion:"), "El error debe ser del campo direccion: " + unico);
        assertTrue(unico.contains(String.valueOf(LARGO_COLUMNA)),
                "El mensaje debe decir cuál es el tope, para que el cliente sepa qué recortar: " + unico);
    }

    @Test
    @DisplayName("Una dirección muy larga, como la que devolvía el mapa, es inválida")
    void direccionLargaComoLaDelMapa_esInvalida() {
        // 300 es el orden de magnitud de una respuesta larga de geocodificación
        // inversa, que es el caso que destapó el bug: la escribe el código, no
        // el usuario, así que el maxLength del campo no la tocaba.
        assertFalse(mensajes(conDireccion("A".repeat(300))).isEmpty());
    }

    @Test
    @DisplayName("La dirección vacía sigue siendo inválida: el tope no reemplaza al @NotBlank")
    void direccionVacia_sigueSiendoInvalida() {
        assertFalse(mensajes(conDireccion("   ")).isEmpty(),
                "El @NotBlank tiene que seguir vigente después de agregar el @Size");
    }
}
