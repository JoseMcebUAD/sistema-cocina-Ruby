package com.oferta;

import com.cocinarubi.DBConstants.TipoEntidadOferta;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.ComidaPedido;
import com.cocinarubi.domain.entity.Oferta;
import com.cocinarubi.domain.entity.OfertaPedido;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.model.OfertaAplicacion;
import com.cocinarubi.domain.model.OfertaAplicacion.LineaConsumo;
import com.cocinarubi.domain.service.OfertaAplicadorService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Persistencia de la nota del cliente en una oferta aplicada (bug #156).
 *
 * <p>Cubre el salto de {@link OfertaAplicacion} a {@link OfertaPedido}, que es
 * donde la nota se perdía: la columna no existía y el aplicador no la copiaba,
 * así que el comentario del combo moría en el navegador.</p>
 *
 * <p>Sin Spring ni base de datos: el aplicador solo arma entidades y las cuelga
 * del pedido para que el cascade las guarde después.</p>
 */
class OfertaAplicadorNotaTest {

    private final OfertaAplicadorService aplicador = new OfertaAplicadorService();

    /** Línea de pedido ya persistida, con el id que el aplicador necesita leer. */
    private LineaConsumo lineaConsumida() {
        Comida comida = Comida.builder().idComida(10).nombreComida("Tinga de pollo").build();
        ComidaPedido cp = ComidaPedido.builder()
                .idComidaPedido(99)
                .comida(comida)
                .precioUnitario(BigDecimal.valueOf(45.0))
                .build();
        return new LineaConsumo(cp, TipoEntidadOferta.COMIDA, 10, "Tinga de pollo",
                BigDecimal.valueOf(45.0), 1);
    }

    private OfertaAplicacion aplicacionCon(String nota) {
        Oferta oferta = Oferta.builder()
                .idOferta(1).nombre("Combo Familiar")
                .precioOferta(BigDecimal.valueOf(40.0))
                .activo(true).build();
        return new OfertaAplicacion(oferta, oferta.getPrecioOferta(),
                BigDecimal.valueOf(5.0), List.of(lineaConsumida()), nota);
    }

    @Test
    @DisplayName("La nota del cliente queda en la oferta persistida")
    void notaQuedaEnLaEntidad() {
        Pedido pedido = Pedido.builder().idPedido(1).build();

        aplicador.guardar(pedido, List.of(aplicacionCon("sin cebolla")));

        assertEquals(1, pedido.getOfertasPedido().size());
        OfertaPedido guardada = pedido.getOfertasPedido().get(0);
        assertEquals("sin cebolla", guardada.getNota(),
                "sin esto el comentario del combo no llega a la cocina");
    }

    @Test
    @DisplayName("Una oferta sin nota se guarda con nota null, no con cadena vacía")
    void sinNotaQuedaNull() {
        // null es lo que esperan el ticket y la app de cocina para no imprimir
        // un renglón de nota en blanco debajo de la oferta.
        Pedido pedido = Pedido.builder().idPedido(1).build();

        aplicador.guardar(pedido, List.of(aplicacionCon(null)));

        assertNull(pedido.getOfertasPedido().get(0).getNota());
    }

    @Test
    @DisplayName("La nota no se contagia entre ofertas del mismo pedido")
    void notaNoSeContagia() {
        Pedido pedido = Pedido.builder().idPedido(1).build();

        aplicador.guardar(pedido, List.of(
                aplicacionCon("sin cebolla"),
                aplicacionCon(null),
                aplicacionCon("extra picante")));

        assertEquals(3, pedido.getOfertasPedido().size());
        assertEquals("sin cebolla", pedido.getOfertasPedido().get(0).getNota());
        assertNull(pedido.getOfertasPedido().get(1).getNota());
        assertEquals("extra picante", pedido.getOfertasPedido().get(2).getNota());
    }
}
