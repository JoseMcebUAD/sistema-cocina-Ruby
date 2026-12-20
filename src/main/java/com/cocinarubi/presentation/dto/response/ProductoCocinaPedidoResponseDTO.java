package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;

public class ProductoCocinaPedidoResponseDTO {

    private int idProductoCocinaPedido;
    private Integer idProductoCocina;
    private String nombreProducto;
    private BigDecimal precioUnitario;
    private int cantidad;

    /**
     * Nota del cliente para esta línea, o {@code null} si no escribió ninguna.
     * Deliberadamente fuera del constructor: añadirla ahí obligaría a tocar
     * todas las llamadas existentes, y el mapper la asigna por setter.
     */
    private String nota;

    public ProductoCocinaPedidoResponseDTO() {}

    public ProductoCocinaPedidoResponseDTO(int idProductoCocinaPedido, Integer idProductoCocina,
                                           String nombreProducto, BigDecimal precioUnitario, int cantidad) {
        this.idProductoCocinaPedido = idProductoCocinaPedido;
        this.idProductoCocina = idProductoCocina;
        this.nombreProducto = nombreProducto;
        this.precioUnitario = precioUnitario;
        this.cantidad = cantidad;
    }

    public int getIdProductoCocinaPedido() { return idProductoCocinaPedido; }
    public void setIdProductoCocinaPedido(int idProductoCocinaPedido) { this.idProductoCocinaPedido = idProductoCocinaPedido; }

    public Integer getIdProductoCocina() { return idProductoCocina; }
    public void setIdProductoCocina(Integer idProductoCocina) { this.idProductoCocina = idProductoCocina; }

    public String getNombreProducto() { return nombreProducto; }
    public void setNombreProducto(String nombreProducto) { this.nombreProducto = nombreProducto; }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; }

    private boolean descuento;
    private BigDecimal precioDescuento;

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
