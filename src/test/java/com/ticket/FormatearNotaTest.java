package com.ticket;

import com.cocinarubi.util.FormatearReciboPedidoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Notas por línea en el ticket (card #96).
 *
 * <p>La nota es lo único del pedido que la cocina tiene que <em>obedecer</em>
 * en vez de servir, así que importa que salga impresa, marcada y separada de
 * los complementos. Estos casos cubren el formateo puro; que la nota llegue
 * desde el carrito hasta la columna lo cubre la prueba de integración del
 * endpoint.</p>
 */
class FormatearNotaTest {

    private static final int ANCHO = 32;

    private final FormatearReciboPedidoService formatter = new FormatearReciboPedidoService();

    @Test
    @DisplayName("Una línea sin nota no imprime nada")
    void sinNotaNoImprimeNada() {
        assertTrue(formatter.formatearNota(null, ANCHO).isEmpty(),
                "null es el caso de la app de cocina y de los pedidos viejos: no debe ocupar papel");
        assertTrue(formatter.formatearNota("", ANCHO).isEmpty());
        assertTrue(formatter.formatearNota("   ", ANCHO).isEmpty());
    }

    @Test
    @DisplayName("La nota sale prefijada para no confundirse con un complemento")
    void notaLlevaPrefijo() {
        List<String> lineas = formatter.formatearNota("sin queso", ANCHO);
        assertEquals(1, lineas.size());
        assertEquals(">> sin queso", lineas.get(0));
    }

    @Test
    @DisplayName("Una nota larga se envuelve al ancho del papel en vez de cortarse")
    void notaLargaSeEnvuelve() {
        String larga = "alergico a los camarones y a cualquier marisco, por favor revisar el aceite";
        List<String> lineas = formatter.formatearNota(larga, ANCHO);

        assertTrue(lineas.size() > 1, "debe ocupar varias líneas");
        for (String l : lineas) {
            assertTrue(l.length() <= ANCHO, "ninguna línea excede el ancho: <" + l + ">");
        }
        // Ninguna palabra puede perderse al envolver: la cocina lee la nota entera.
        String reconstruida = String.join(" ", lineas).replace(">> ", "");
        for (String palabra : larga.split("\\s+")) {
            assertTrue(reconstruida.contains(palabra), "se perdió la palabra: " + palabra);
        }
    }

    @Test
    @DisplayName("Los espacios de los extremos no se imprimen")
    void recortaEspacios() {
        assertEquals(">> sin cebolla", formatter.formatearNota("  sin cebolla  ", ANCHO).get(0));
    }
}
