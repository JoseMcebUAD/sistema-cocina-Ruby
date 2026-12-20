package com.cocinarubi.util;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import com.cocinarubi.presentation.dto.response.BasicoPedidoExtraResponseDTO;
import com.cocinarubi.presentation.dto.response.BasicoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComidaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComplementoPredeterminadoComidaResponseDTO;
import com.cocinarubi.presentation.dto.response.ComplementoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComboPedidoResponseDTO;

public class FormatearReciboPedidoService extends FormatearReciboService {

    public List<String> formatProductBlock(ComidaPedidoResponseDTO comida, String precio, int anchoEfectivo) {
        List<String> lineas = new ArrayList<>();

        boolean esOferta = comida.isDescuento();

        String lineaComida = (esOferta ? "[DESCUENTO] " : "")
                + comida.getTamanoPorcion() + " " + comida.getNombreComida();

        List<ComplementoResponseDTO> complementos = comida.getComplementos();
        List<ComplementoPredeterminadoComidaResponseDTO> predeterminados = comida.getComplementosPredeterminados();

        boolean hayComplementos = complementos != null && !complementos.isEmpty();
        boolean hayPredeterminados = predeterminados != null && !predeterminados.isEmpty();

        List<String> lineasComida = formatearItemConPrecio(lineaComida, precio, anchoEfectivo);
        if (esOferta) {
            // Intenta agregar el descuento al final de la última línea ya formateada.
            // Si no cabe, lo alinea a la derecha en una línea nueva.
            String sufDescuento = " -" + FORMATO_PRECIO.format(comida.getPrecioUnitario().subtract(comida.getPrecioDescuento()))
                    + " = " + FORMATO_PRECIO.format(comida.getPrecioDescuento());
            String ultimaLinea = lineasComida.get(lineasComida.size() - 1);
            if (ultimaLinea.length() + sufDescuento.length() <= anchoEfectivo) {
                lineasComida.set(lineasComida.size() - 1, ultimaLinea + sufDescuento);
            } else {
                lineasComida.add(alinearDerechaCompleto(sufDescuento.trim(), anchoEfectivo));
            }
        }
        lineas.addAll(lineasComida);

        if (hayComplementos || hayPredeterminados) {
            lineas.add("");
        }

        if (hayComplementos) {
            for (ComplementoResponseDTO compl : complementos) {
                String nombreCompl = compl.getNombreComplemento();
                BigDecimal precioComp = compl.getPrecioExtra();
                if (precioComp != null && precioComp.compareTo(BigDecimal.ZERO) != 0) {
                    lineas.addAll(formatearItemConPrecio(nombreCompl, FORMATO_PRECIO.format(precioComp), anchoEfectivo));
                } else {
                    lineas.addAll(dividirTexto(nombreCompl, anchoEfectivo));
                }
            }
        }

        if (hayPredeterminados) {
            for (ComplementoPredeterminadoComidaResponseDTO pred : predeterminados) {
                String nombre = pred.getCantidad() > 1
                        ? pred.getCantidad() + "x " + pred.getNombreComplemento()
                        : pred.getNombreComplemento();
                lineas.add(nombre);
            }
        }

        return lineas;
    }

    public List<String> formatBasicoBlock(BasicoPedidoResponseDTO basico, String precio, int anchoEfectivo) {
        List<String> lineas = new ArrayList<>();

        // basicoDTO puede ser null si id_basico fue SET NULL (básico eliminado)
        if (basico.getBasico() == null) {
            lineas.add(construirLineaConPrecio("(básico eliminado)", precio, anchoEfectivo));
            return lineas;
        }

        List<ComplementoResponseDTO> complementos = basico.getBasico().getComplementos();
        List<BasicoPedidoExtraResponseDTO> extras = basico.getExtras();

        boolean hayComplementos = complementos != null && !complementos.isEmpty();
        boolean hayExtras = extras != null && !extras.isEmpty();

        lineas.addAll(formatearItemConPrecio(basico.getBasico().getNombreComida(), precio, anchoEfectivo));

        if (hayComplementos || hayExtras) {
            lineas.add("");
        }

        if (hayComplementos) {
            for (ComplementoResponseDTO compl : complementos) {
                lineas.addAll(dividirTexto(compl.getNombreComplemento(), anchoEfectivo));
            }
        }

        if (hayExtras) {
            for (BasicoPedidoExtraResponseDTO extra : extras) {
                String descripcion = extra.getCantidad() + "x " + extra.getNombreComplemento();
                BigDecimal precioExtra = extra.getPrecio();
                if (precioExtra != null && precioExtra.compareTo(BigDecimal.ZERO) != 0) {
                    lineas.addAll(formatearItemConPrecio(descripcion, FORMATO_PRECIO.format(precioExtra), anchoEfectivo));
                } else {
                    lineas.addAll(dividirTexto(descripcion, anchoEfectivo));
                }
            }
        }

        return lineas;
    }

    /**
     * Formato del bloque Combo para el ticket:
     * <pre>
     * COMBO descripcionCombo   $precio
     *   - producto1
     *   - producto2
     * </pre>
     */
    public List<String> formatComboBlock(ComboPedidoResponseDTO combo, String precio, int anchoEfectivo) {
        List<String> lineas = new ArrayList<>();
        String encabezado = "COMBO " + (combo.getDescripcion() != null ? combo.getDescripcion() : "");
        List<String> nombres = combo.getNombresProductos();
        boolean hayProductos = nombres != null && !nombres.isEmpty();

        lineas.addAll(formatearItemConPrecio(encabezado, precio, anchoEfectivo));

        if (hayProductos) {
            for (String nombre : nombres) {
                lineas.addAll(dividirTexto("  - " + nombre, anchoEfectivo));
            }
        }

        return lineas;
    }

    /**
     * Líneas de la nota que el cliente escribió para una línea del pedido.
     *
     * <p>Va prefijada con {@code >>} y envuelta al ancho del papel: la cocina
     * tiene que distinguirla de un complemento de un vistazo, porque un
     * complemento se sirve y una nota se obedece («sin queso», «alérgico a los
     * camarones»). Lista vacía cuando la línea no lleva nota, que es el caso
     * de todo lo que manda la app de cocina y de los pedidos anteriores a la
     * columna.</p>
     */
    public List<String> formatearNota(String nota, int anchoEfectivo) {
        if (nota == null || nota.isBlank()) return List.of();
        return dividirTexto(">> " + nota.trim(), anchoEfectivo);
    }
}

