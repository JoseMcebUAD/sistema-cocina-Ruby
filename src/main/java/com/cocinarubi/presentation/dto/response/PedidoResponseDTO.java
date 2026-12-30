package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.DBConstants.TipoDescuento;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class PedidoResponseDTO {

    private int idPedido;
    private MetodoPago metodoPagoPrincipal;
    private MetodoPago metodoPagoSecundario;
    private TipoPedido tipoPedido;
    private LocalDateTime fechaExpedicionPedido;
    private PedidoCreadoDesde pedidoCreadoDesde;
    private BigDecimal precioFinalOrden;
    private BigDecimal pagoClientePrincipal;
    private BigDecimal cambio;
    private String uuidCliente;
    /**
     * Nombre del cliente, ya resuelto sea cual sea el origen del pedido.
     *
     * <p>Antes el nombre solo viajaba dentro de {@code pedidoCocina} y {@code domicilioCocina}, que
     * son null en los pedidos WEB: el frontend recibía únicamente {@code uuidCliente} y acababa
     * pintando un placeholder ("Cliente f381215f") aunque la BD tuviera el nombre. La vista SQL
     * {@code vista_resumen_pedido} sí lo resolvía con COALESCE, así que consulta y API no coincidían.
     *
     * <p>Se expone en la raíz —y no dentro de {@code domicilio}— porque el hueco no era exclusivo de
     * los domicilios: WEB + PICK_UP tenía el mismo problema.
     */
    private String nombreCliente;
    private TipoDescuento tipoDescuento;
    private boolean pagado;
    /**
     * Estado del pago en MercadoPago: "approved", "pending", "rejected", "in_process",
     * "cancelled", "refunded". {@code null} si el pedido no usa MERCADO_PAGO o no tiene
     * transacción registrada aún.
     */
    private String estadoPagoMercadoPago;
    /**
     * Instante en que MercadoPago aprobó el pago (zona Mérida). {@code null} si el pago
     * aún no fue aprobado o el pedido no usa MERCADO_PAGO.
     */
    private LocalDateTime fechaPagoMercadoPago;
    /**
     * Monto neto acreditado en cuenta tras comisión MP.
     * {@code null} para pedidos que no usan MERCADO_PAGO, en estados no aprobados,
     * o para pagos registrados antes de esta versión.
     */
    private BigDecimal montoNetoMp;
    /**
     * Comisión cobrada por MP al vendedor (suma de fee_details con fee_payer=seller).
     * {@code null} si el pago no tiene fee_details o no usa MERCADO_PAGO.
     */
    private BigDecimal montoComisionMp;
    /**
     * Nuevo {@code initPoint} generado al editar un pedido MP no pagado (CA7). Presente
     * solo en la respuesta de {@code PUT /web/pedidos/{id}}; {@code null} en todos los
     * demás contextos.
     */
    private String nuevoInitPointMP;
    private boolean impreso;
    /**
     * Instante en que el pedido salió de la ventana de prórroga y se envió a cocina.
     * {@code null} significa que el pedido aún está dentro de la ventana de 3 minutos
     * y el cliente puede editarlo; los dashboards de cocina lo ignoran en ese estado.
     */
    private LocalDateTime confirmadoCocinaEn;
    /**
     * Instante desde el cual arranca la ventana de 3 min de edición del cliente (HU33).
     * Para pedidos no-MP coincide con {@code fechaExpedicionPedido}. Para
     * {@code MERCADO_PAGO} es {@code null} hasta que el webhook approved confirma el
     * pago, momento en que se setea a {@code NOW()}. La web usa este campo para el
     * countdown; si llega {@code null} muestra "Esperando confirmación de pago".
     */
    private LocalDateTime fechaInicioVentana;
    private String comentario;

    /**
     * Cuánto le descontó la suscripción semanal a este pedido. Lo setean
     * {@code PedidoService.save/update} tras el mapeo, igual que
     * {@code tarifasAplicadas}: el mapper no lo resuelve porque tendría que leer
     * {@code suscripcion_consumo} en cada pedido listado.
     *
     * <p>Viaja para que la confirmación y el ticket puedan decir «tu suscripción
     * cubrió $X» con el número real que se aplicó al cobro, no con el de la
     * simulación previa del carrito. Es cero cuando no hubo cobertura.</p>
     */
    private BigDecimal montoCubiertoSuscripcion;
    private List<ComidaPedidoResponseDTO> comidas;
    private List<DesayunoPedidoResponseDTO> desayunos;
    private List<BasicoPedidoResponseDTO> basicos;
    private List<ProductoCocinaPedidoResponseDTO> productosCocina;
    private PedidoDomicilioResponseDTO domicilio;
    private PedidoDomicilioCocinaResponseDTO domicilioCocina;
    private PedidoCocinaResponseDTO pedidoCocina;
    private List<String> tarifasAplicadas;
    private List<TarifaEspecialAplicadaResponseDTO> tarifasEspeciales;
    private List<OfertaPedidoResponseDTO> ofertasAplicadas;

    public PedidoResponseDTO() {}

    public PedidoResponseDTO(int idPedido, MetodoPago metodoPagoPrincipal, MetodoPago metodoPagoSecundario,
                             TipoPedido tipoPedido,
                             LocalDateTime fechaExpedicionPedido, PedidoCreadoDesde pedidoCreadoDesde,
                             BigDecimal precioFinalOrden, BigDecimal pagoClientePrincipal, BigDecimal cambio,
                             String uuidCliente, boolean pagado, boolean impreso, String comentario,
                             List<ComidaPedidoResponseDTO> comidas,
                             List<DesayunoPedidoResponseDTO> desayunos,
                             List<BasicoPedidoResponseDTO> basicos,
                             List<ProductoCocinaPedidoResponseDTO> productosCocina,
                             PedidoDomicilioResponseDTO domicilio,
                             PedidoDomicilioCocinaResponseDTO domicilioCocina,
                             PedidoCocinaResponseDTO pedidoCocina) {
        this.idPedido = idPedido;
        this.metodoPagoPrincipal = metodoPagoPrincipal;
        this.metodoPagoSecundario = metodoPagoSecundario;
        this.tipoPedido = tipoPedido;
        this.fechaExpedicionPedido = fechaExpedicionPedido;
        this.pedidoCreadoDesde = pedidoCreadoDesde;
        this.precioFinalOrden = precioFinalOrden;
        this.pagoClientePrincipal = pagoClientePrincipal;
        this.cambio = cambio;
        this.uuidCliente = uuidCliente;
        this.pagado = pagado;
        this.impreso = impreso;
        this.comentario = comentario;
        this.comidas = comidas;
        this.desayunos = desayunos;
        this.basicos = basicos;
        this.productosCocina = productosCocina;
        this.domicilio = domicilio;
        this.domicilioCocina = domicilioCocina;
        this.pedidoCocina = pedidoCocina;
    }

    public int getIdPedido() { return idPedido; }
    public void setIdPedido(int idPedido) { this.idPedido = idPedido; }

    public MetodoPago getMetodoPagoPrincipal() { return metodoPagoPrincipal; }
    public void setMetodoPagoPrincipal(MetodoPago metodoPagoPrincipal) { this.metodoPagoPrincipal = metodoPagoPrincipal; }

    public MetodoPago getMetodoPagoSecundario() { return metodoPagoSecundario; }
    public void setMetodoPagoSecundario(MetodoPago metodoPagoSecundario) { this.metodoPagoSecundario = metodoPagoSecundario; }

    public TipoPedido getTipoPedido() { return tipoPedido; }
    public void setTipoPedido(TipoPedido tipoPedido) { this.tipoPedido = tipoPedido; }

    public LocalDateTime getFechaExpedicionPedido() { return fechaExpedicionPedido; }
    public void setFechaExpedicionPedido(LocalDateTime fechaExpedicionPedido) { this.fechaExpedicionPedido = fechaExpedicionPedido; }

    public PedidoCreadoDesde getPedidoCreadoDesde() { return pedidoCreadoDesde; }
    public void setPedidoCreadoDesde(PedidoCreadoDesde pedidoCreadoDesde) { this.pedidoCreadoDesde = pedidoCreadoDesde; }

    public BigDecimal getPrecioFinalOrden() { return precioFinalOrden; }
    public void setPrecioFinalOrden(BigDecimal precioFinalOrden) { this.precioFinalOrden = precioFinalOrden; }

    public BigDecimal getPagoClientePrincipal() { return pagoClientePrincipal; }
    public void setPagoClientePrincipal(BigDecimal pagoClientePrincipal) { this.pagoClientePrincipal = pagoClientePrincipal; }

    public BigDecimal getCambio() { return cambio; }
    public void setCambio(BigDecimal cambio) { this.cambio = cambio; }

    public String getUuidCliente() { return uuidCliente; }
    public void setUuidCliente(String uuidCliente) { this.uuidCliente = uuidCliente; }

    public String getNombreCliente() { return nombreCliente; }
    public void setNombreCliente(String nombreCliente) { this.nombreCliente = nombreCliente; }

    public TipoDescuento getTipoDescuento() { return tipoDescuento; }
    public void setTipoDescuento(TipoDescuento tipoDescuento) { this.tipoDescuento = tipoDescuento; }

    public boolean isPagado() { return pagado; }
    public void setPagado(boolean pagado) { this.pagado = pagado; }

    public String getEstadoPagoMercadoPago() { return estadoPagoMercadoPago; }
    public void setEstadoPagoMercadoPago(String estadoPagoMercadoPago) { this.estadoPagoMercadoPago = estadoPagoMercadoPago; }

    public LocalDateTime getFechaPagoMercadoPago() { return fechaPagoMercadoPago; }
    public void setFechaPagoMercadoPago(LocalDateTime fechaPagoMercadoPago) { this.fechaPagoMercadoPago = fechaPagoMercadoPago; }

    public BigDecimal getMontoNetoMp() { return montoNetoMp; }
    public void setMontoNetoMp(BigDecimal montoNetoMp) { this.montoNetoMp = montoNetoMp; }

    public BigDecimal getMontoComisionMp() { return montoComisionMp; }
    public void setMontoComisionMp(BigDecimal montoComisionMp) { this.montoComisionMp = montoComisionMp; }

    public String getNuevoInitPointMP() { return nuevoInitPointMP; }
    public void setNuevoInitPointMP(String nuevoInitPointMP) { this.nuevoInitPointMP = nuevoInitPointMP; }

    public boolean isImpreso() { return impreso; }
    public void setImpreso(boolean impreso) { this.impreso = impreso; }

    public LocalDateTime getConfirmadoCocinaEn() { return confirmadoCocinaEn; }
    public void setConfirmadoCocinaEn(LocalDateTime confirmadoCocinaEn) { this.confirmadoCocinaEn = confirmadoCocinaEn; }

    public LocalDateTime getFechaInicioVentana() { return fechaInicioVentana; }
    public void setFechaInicioVentana(LocalDateTime fechaInicioVentana) { this.fechaInicioVentana = fechaInicioVentana; }

    public String getComentario() { return comentario; }
    public void setComentario(String comentario) { this.comentario = comentario; }

    public List<ComidaPedidoResponseDTO> getComidas() { return comidas; }
    public void setComidas(List<ComidaPedidoResponseDTO> comidas) { this.comidas = comidas; }

    public List<DesayunoPedidoResponseDTO> getDesayunos() { return desayunos; }
    public void setDesayunos(List<DesayunoPedidoResponseDTO> desayunos) { this.desayunos = desayunos; }

    public List<BasicoPedidoResponseDTO> getBasicos() { return basicos; }
    public void setBasicos(List<BasicoPedidoResponseDTO> basicos) { this.basicos = basicos; }

    public List<ProductoCocinaPedidoResponseDTO> getProductosCocina() { return productosCocina; }
    public void setProductosCocina(List<ProductoCocinaPedidoResponseDTO> productosCocina) { this.productosCocina = productosCocina; }

    public PedidoDomicilioResponseDTO getDomicilio() { return domicilio; }
    public void setDomicilio(PedidoDomicilioResponseDTO domicilio) { this.domicilio = domicilio; }

    public PedidoDomicilioCocinaResponseDTO getDomicilioCocina() { return domicilioCocina; }
    public void setDomicilioCocina(PedidoDomicilioCocinaResponseDTO domicilioCocina) { this.domicilioCocina = domicilioCocina; }

    public PedidoCocinaResponseDTO getPedidoCocina() { return pedidoCocina; }
    public void setPedidoCocina(PedidoCocinaResponseDTO pedidoCocina) { this.pedidoCocina = pedidoCocina; }

    public List<String> getTarifasAplicadas() { return tarifasAplicadas; }
    public void setTarifasAplicadas(List<String> tarifasAplicadas) { this.tarifasAplicadas = tarifasAplicadas; }

    public List<TarifaEspecialAplicadaResponseDTO> getTarifasEspeciales() { return tarifasEspeciales; }
    public void setTarifasEspeciales(List<TarifaEspecialAplicadaResponseDTO> tarifasEspeciales) { this.tarifasEspeciales = tarifasEspeciales; }

    public List<OfertaPedidoResponseDTO> getOfertasAplicadas() { return ofertasAplicadas; }
    public void setOfertasAplicadas(List<OfertaPedidoResponseDTO> ofertasAplicadas) { this.ofertasAplicadas = ofertasAplicadas; }

    public BigDecimal getMontoCubiertoSuscripcion() { return montoCubiertoSuscripcion; }
    public void setMontoCubiertoSuscripcion(BigDecimal montoCubiertoSuscripcion) { this.montoCubiertoSuscripcion = montoCubiertoSuscripcion; }
}
