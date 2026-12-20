package com.cocinarubi.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class ProductoCocinaPedidoDTO {

    @NotNull(message = "El id del producto de cocina no puede ser nulo")
    @Positive(message = "El id del producto de cocina debe ser mayor a cero")
    @JsonProperty("idProductoCocina")
    private Integer idProductoCocina;

    @Positive(message = "El precio unitario debe ser mayor a cero")
    @JsonProperty("precioUnitario")
    private BigDecimal precioUnitario;

    @NotNull(message = "La cantidad no puede ser nula")
    @Positive(message = "La cantidad debe ser mayor a cero")
    @JsonProperty("cantidad")
    private Integer cantidad;

    public ProductoCocinaPedidoDTO() {}

    public ProductoCocinaPedidoDTO(Integer idProductoCocina, BigDecimal precioUnitario, Integer cantidad) {
        this.idProductoCocina = idProductoCocina;
        this.precioUnitario = precioUnitario;
        this.cantidad = cantidad;
    }

    @JsonProperty("descuento")
    private boolean descuento;

    @Positive(message = "El precio de descuento debe ser mayor a cero")
    @JsonProperty("precioDescuento")
    private BigDecimal precioDescuento;

    /**
     * Indicación del cliente para esta línea («sin queso»). Opcional: la app de
     * cocina no lo manda y los clientes que no escriben nada tampoco, así que
     * llega {@code null} y la línea se guarda igual que antes.
     */
    @Size(max = 150, message = "La nota de la línea no puede exceder 150 caracteres")
    @JsonProperty("nota")
    private String nota;

    public Integer getIdProductoCocina() { return idProductoCocina; }
    public void setIdProductoCocina(Integer idProductoCocina) { this.idProductoCocina = idProductoCocina; }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }

    public Integer getCantidad() { return cantidad; }
    public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
