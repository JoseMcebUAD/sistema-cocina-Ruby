package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;

public class DesayunoPedidoResponseDTO {

    private int idDesayunoPedido;
    private Integer idDesayuno;
    private String nombreDesayuno;
    private BigDecimal precio;

    /**
     * Nota del cliente para esta línea, o {@code null} si no escribió ninguna.
     * Deliberadamente fuera del constructor: añadirla ahí obligaría a tocar
     * todas las llamadas existentes, y el mapper la asigna por setter.
     */
    private String nota;

    public DesayunoPedidoResponseDTO() {}

    public DesayunoPedidoResponseDTO(int idDesayunoPedido, Integer idDesayuno, String nombreDesayuno, BigDecimal precio) {
        this.idDesayunoPedido = idDesayunoPedido;
        this.idDesayuno = idDesayuno;
        this.nombreDesayuno = nombreDesayuno;
        this.precio = precio;
    }

    public int getIdDesayunoPedido() { return idDesayunoPedido; }
    public void setIdDesayunoPedido(int idDesayunoPedido) { this.idDesayunoPedido = idDesayunoPedido; }

    public Integer getIdDesayuno() { return idDesayuno; }
    public void setIdDesayuno(Integer idDesayuno) { this.idDesayuno = idDesayuno; }

    public String getNombreDesayuno() { return nombreDesayuno; }
    public void setNombreDesayuno(String nombreDesayuno) { this.nombreDesayuno = nombreDesayuno; }

    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio = precio; }

    private boolean descuento;
    private BigDecimal precioDescuento;

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
