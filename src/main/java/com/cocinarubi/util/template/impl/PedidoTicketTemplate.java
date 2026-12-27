package com.cocinarubi.util.template.impl;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.TipoDescuento;
import com.cocinarubi.presentation.dto.response.BasicoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComidaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.DesayunoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.OfertaPedidoLineaResponseDTO;
import com.cocinarubi.presentation.dto.response.OfertaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoDomicilioCocinaResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoDomicilioResponseDTO;
import com.cocinarubi.presentation.dto.response.ProductoCocinaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.TarifaEspecialAplicadaResponseDTO;
import com.cocinarubi.util.FormatearReciboPedidoService;
import com.cocinarubi.util.template.AbstractOrderTemplate;
import com.cocinarubi.util.template.data.PedidoTicketData;
import com.github.anastaciocintra.escpos.EscPos;

public class PedidoTicketTemplate extends AbstractOrderTemplate<PedidoTicketData> {

    private static final Map<String, String> ETIQUETA_TIPO_PEDIDO = Map.of(
        "PICK_UP", "PICK_UP",
        "DOMICILIO", "DOMICILIO",
        "MOSTRADOR", "COMEDOR"
    );

    private static final Map<String, String> ETIQUETA_METODO_PAGO = Map.of(
        "EFECTIVO", "Efectivo",
        "TARJETA", "Tarjeta",
        "TRANSFERENCIA", "Transferencia",
        "MERCADO_PAGO", "MercadoPago"
    );

    private final FormatearReciboPedidoService formatter = new FormatearReciboPedidoService();
    int anchoEfectivo = Constants.ANCHO_TICKET / 2;

    public PedidoTicketTemplate(PedidoTicketData data) {
        super(data);
    }

    @Override
    protected void renderSpecificDetails(EscPos escpos) throws IOException {
        PedidoTicketData data = getData();

        // Encabezado: fecha, tipo y nombre de cliente (COCINA PICK_UP / MOSTRADOR / DOMICILIO)
        if (data.getFechaExpedicionPedido() != null) {
            escpos.writeLF(FORMATO_FECHA.format(data.getFechaExpedicionPedido()));
        }
        escpos.writeLF("Tipo: " + ETIQUETA_TIPO_PEDIDO.getOrDefault(
            data.getTipoPedido().name(), data.getTipoPedido().name()));

        if (data.getNombreCliente() != null && !data.getNombreCliente().isBlank()) {
            escpos.writeLF("Cliente: " + data.getNombreCliente());
        }
        
        if (data.getMetodoPagoSecundario() != null) {
            printDobleMetodoPago(escpos, data);
        } else if (data.getMetodoPagoPrincipal() != null) {
            escpos.writeLF("Método de pago: " + ETIQUETA_METODO_PAGO.getOrDefault(
                data.getMetodoPagoPrincipal().name(), data.getMetodoPagoPrincipal().name()));
        } else {
            escpos.writeLF("Método de pago: Sin definir");
        }
        // Método de pago y totales
        escpos.writeLF(subtitleStyle, formatter.formatearLineaTotal("TOTAL", FORMATO_PRECIO.format(data.getPrecioFinalOrden()), anchoEfectivo));

        if (data.getTipoDescuento() == TipoDescuento.COMIDAS_DIEZ) {
            escpos.writeLF("* Se aplico descuento de $10 por las 12 comidas");
        }

        // Sección de entrega a domicilio (WEB usa PedidoDomicilioResponseDTO,
        // COCINA usa PedidoDomicilioCocinaResponseDTO)
        renderDomicilio(escpos, data.getDomicilio(), data.getTarifasEspeciales());
        renderDomicilioCocina(escpos, data.getDomicilioCocina(), data.getTarifasEspeciales());
        escpos.feed(1);

        // Líneas de productos
        renderComidas(escpos, data.getComidas());
        renderDesayunos(escpos, data.getDesayunos());
        renderBasicos(escpos, data.getBasicos());
        renderProductosCocina(escpos, data.getProductosCocina());

        // Ofertas aplicadas al pedido (nombre, productos consumidos y ahorro)
        renderOfertas(escpos, data.getOfertasAplicadas());

        // Nota libre del operador (comentario del pedido)
        renderComentario(escpos, data.getComentario());

        escpos.feed(5);
    }

    @Override
    protected void renderFooter(EscPos escpos) throws IOException {
        escpos.cut(EscPos.CutMode.FULL);
    }

    private void renderComidas(EscPos escpos, List<ComidaPedidoResponseDTO> comidas) throws IOException {
        if (comidas == null || comidas.isEmpty()) return;

        for (int i = 0; i < comidas.size(); i++) {
            ComidaPedidoResponseDTO comida = comidas.get(i);
            BigDecimal precioEfectivo = comida.getPrecioUnitario();
            String precio = FORMATO_PRECIO.format(precioEfectivo);
            for (String linea : formatter.formatProductBlock(comida, precio, anchoEfectivo)) {
                if (linea.isEmpty()) escpos.feed(1);
                else escpos.writeLF(subtitleStyle, linea);
            }
            for (String linea : formatter.formatearNota(comida.getNota(), anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
            if (i < comidas.size() - 1) {
                escpos.writeLF("----");
            }
        }
        escpos.writeLF(Constants.SEPARADOR_TICKET).feed(1);
    }

    private void renderDesayunos(EscPos escpos, List<DesayunoPedidoResponseDTO> desayunos) throws IOException {
        if (desayunos == null || desayunos.isEmpty()) return;
        for (DesayunoPedidoResponseDTO d : desayunos) {
            BigDecimal precioEfectivo = d.isDescuento() ? d.getPrecioDescuento() : d.getPrecio();
            String precio = FORMATO_PRECIO.format(precioEfectivo);
            for (String linea : formatter.formatearDetalleOrden(d.getNombreDesayuno(), precio, anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
            for (String linea : formatter.formatearNota(d.getNota(), anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
        }
    }

    private void renderBasicos(EscPos escpos, List<BasicoPedidoResponseDTO> basicos) throws IOException {
        if (basicos == null || basicos.isEmpty()) return;
        for (BasicoPedidoResponseDTO b : basicos) {
            BigDecimal precioEfectivo = b.isDescuento() ? b.getPrecioDescuento() : b.getPrecioUnitario();
            String precio = FORMATO_PRECIO.format(precioEfectivo);
            for (String linea : formatter.formatBasicoBlock(b, precio, anchoEfectivo)) {
                if (linea.isEmpty()) escpos.feed(1);
                else escpos.writeLF(subtitleStyle,linea);
            }
            for (String linea : formatter.formatearNota(b.getNota(), anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
        }
    }

    private void renderProductosCocina(EscPos escpos, List<ProductoCocinaPedidoResponseDTO> productos) throws IOException {
        if (productos == null || productos.isEmpty()) return;
        for (ProductoCocinaPedidoResponseDTO p : productos) {
            String descripcion = p.getCantidad() + "x " + p.getNombreProducto();
            BigDecimal precioEfectivo = p.isDescuento() ? p.getPrecioDescuento() : p.getPrecioUnitario();
            String precio = FORMATO_PRECIO.format(
                    precioEfectivo.multiply(java.math.BigDecimal.valueOf(p.getCantidad())));
            for (String linea : formatter.formatearDetalleOrden(descripcion, precio, anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
            for (String linea : formatter.formatearNota(p.getNota(), anchoEfectivo)) {
                escpos.writeLF(subtitleStyle, linea);
            }
        }
    }

    // Domicilio WEB: ruta, tarifa base, tarifas especiales (una fila c/u) y dirección
    private void renderDomicilio(EscPos escpos, PedidoDomicilioResponseDTO domicilio,
            List<TarifaEspecialAplicadaResponseDTO> tarifasEspeciales) throws IOException {
        if (domicilio == null) return;
        escpos.feed(1);
        escpos.writeLF("DOMICILIO");
        if (domicilio.getNombreRuta() != null) {
            escpos.writeLF("Ruta: " + domicilio.getNombreRuta());
        }
        if (domicilio.getTarifa() != null) {
            escpos.writeLF(formatter.formatearLineaTotal("Tarifa", FORMATO_PRECIO.format(domicilio.getTarifa())));
        }
        if (tarifasEspeciales != null) {
            for (TarifaEspecialAplicadaResponseDTO te : tarifasEspeciales) {
                escpos.writeLF(formatter.formatearLineaTotal(te.getNombreTarifa(), FORMATO_PRECIO.format(te.getPrecioTarifa())));
            }
        }
        if (domicilio.getDireccion() != null) {
            escpos.writeLF("Dir: " + domicilio.getDireccion());
        }
        if (domicilio.getCodigo() != null) {
            escpos.writeLF("Cod: " + domicilio.getCodigo());
        }
        escpos.writeLF(Constants.SEPARADOR_TICKET);
    }

    // Domicilio COCINA: nombre cliente, ruta, tarifa base, tarifas especiales (una fila c/u) y dirección
    private void renderDomicilioCocina(EscPos escpos, PedidoDomicilioCocinaResponseDTO domicilio,
            List<TarifaEspecialAplicadaResponseDTO> tarifasEspeciales) throws IOException {
        if (domicilio == null) return;
        escpos.feed(1);
        escpos.writeLF("DOMICILIO");
        if (domicilio.getNombreRuta() != null) {
            escpos.writeLF("Ruta: " + domicilio.getNombreRuta());
        }
        if (domicilio.getPrecioTarifa() != null) {
            escpos.writeLF(formatter.formatearLineaTotal("Tarifa", FORMATO_PRECIO.format(domicilio.getPrecioTarifa())));
        }
        if (tarifasEspeciales != null) {
            for (TarifaEspecialAplicadaResponseDTO te : tarifasEspeciales) {
                escpos.writeLF(formatter.formatearLineaTotal(te.getNombreTarifa(), FORMATO_PRECIO.format(te.getPrecioTarifa())));
            }
        }
        if (domicilio.getDomicilio() != null) {
            escpos.writeLF("Dir: " + domicilio.getDomicilio());
        }
        if (domicilio.getTelefono() != null) {
            escpos.writeLF("Tel: " + domicilio.getTelefono());
        }
        escpos.writeLF(Constants.SEPARADOR_TICKET);
    }

    private void printDobleMetodoPago(EscPos escpos, PedidoTicketData data) throws IOException {
        BigDecimal pagoSecundario = data.getPrecioFinalOrden()
                .subtract(data.getPagoClientePrincipal() != null ? data.getPagoClientePrincipal() : BigDecimal.ZERO);
        escpos.write("Pago en " + ETIQUETA_METODO_PAGO.getOrDefault(
                data.getMetodoPagoPrincipal().name(), data.getMetodoPagoPrincipal().name()) + ": ")
              .writeLF(subtitleStyle, FORMATO_PRECIO.format(data.getPagoClientePrincipal()));
        escpos.write("Pago en " + ETIQUETA_METODO_PAGO.getOrDefault(
                data.getMetodoPagoSecundario().name(), data.getMetodoPagoSecundario().name()) + ": ")
              .writeLF(subtitleStyle, FORMATO_PRECIO.format(pagoSecundario));
    }

    private void renderOfertas(EscPos escpos, List<OfertaPedidoResponseDTO> ofertas) throws IOException {
        if (ofertas == null || ofertas.isEmpty()) return;
        escpos.feed(1);
        escpos.writeLF(Constants.SEPARADOR_TICKET);
        escpos.writeLF(subtitleStyle, "OFERTAS APLICADAS");

        for (OfertaPedidoResponseDTO o : ofertas) {
            escpos.writeLF(formatter.formatearLineaTotal(
                    o.getNombreOferta(),
                    FORMATO_PRECIO.format(o.getPrecioAplicado()),
                    anchoEfectivo));

            if (o.getProductos() != null) {
                for (OfertaPedidoLineaResponseDTO ln : o.getProductos()) {
                    escpos.writeLF("  - " + ln.getCantidadConsumida() + "x " + ln.getNombreProducto());
                }
            }

            if (o.getAhorro() != null) {
                escpos.writeLF(formatter.formatearLineaTotal(
                        "  Ahorro",
                        "-" + FORMATO_PRECIO.format(o.getAhorro()),
                        anchoEfectivo));
            }
        }
    }

    // Nota libre del operador; se imprime al final antes del corte
    private void renderComentario(EscPos escpos, String comentario) throws IOException {
        if (comentario == null || comentario.isBlank()) return;
        escpos.feed(1);
        escpos.writeLF(Constants.SEPARADOR_TICKET);
        escpos.writeLF("Nota: " + comentario);
    }
}
