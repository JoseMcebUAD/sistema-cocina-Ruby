package com.cocinarubi.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class DesayunoPedidoDTO {

    @NotNull(message = "El id del desayuno no puede ser nulo")
    @Positive(message = "El id del desayuno debe ser mayor a cero")
    @JsonProperty("idDesayuno")
    private Integer idDesayuno;

    @Positive(message = "El precio debe ser mayor a cero")
    @JsonProperty("precio")
    private BigDecimal precio;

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

    public DesayunoPedidoDTO() {}

    public DesayunoPedidoDTO(Integer idDesayuno, BigDecimal precio) {
        this.idDesayuno = idDesayuno;
        this.precio = precio;
    }

    public Integer getIdDesayuno() { return idDesayuno; }
    public void setIdDesayuno(Integer idDesayuno) { this.idDesayuno = idDesayuno; }

    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio = precio; }

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
