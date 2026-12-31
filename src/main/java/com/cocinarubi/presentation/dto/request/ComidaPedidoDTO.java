package com.cocinarubi.presentation.dto.request;

import com.cocinarubi.DBConstants.TamanoPorcion;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class ComidaPedidoDTO {

    @NotNull(message = "El id de la comida no puede ser nulo")
    @Positive(message = "El id de la comida debe ser mayor a cero")
    @JsonProperty("idComida")
    private Integer idComida;

    @Positive(message = "El precio unitario debe ser mayor a cero")
    @JsonProperty("precioUnitario")
    private BigDecimal precioUnitario;

    @NotNull(message = "El tamaño de porción no puede ser nulo")
    @JsonProperty("tamanoPorcion")
    private TamanoPorcion tamanoPorcion;

    @JsonProperty("complementos")
    private List<ComplementoPedidoDTO> complementos = new ArrayList<>();

    /**
     * Sustituciones de complementos predeterminados solicitadas por el cliente.
     * Solo aplica cuando la comida tiene {@code permiteSwapPredeterminados = true}.
     * Lista vacía (o ausente) cuando no hay ningún swap — el DTO antiguo no lo manda.
     */
    @JsonProperty("swaps")
    private List<ComplementoSwapPedidoDTO> swaps = new ArrayList<>();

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

    public ComidaPedidoDTO() {}

    public ComidaPedidoDTO(Integer idComida, BigDecimal precioUnitario,
                           TamanoPorcion tamanoPorcion, List<ComplementoPedidoDTO> complementos) {
        this.idComida = idComida;
        this.precioUnitario = precioUnitario;
        this.tamanoPorcion = tamanoPorcion;
        this.complementos = complementos != null ? complementos : new ArrayList<>();
    }

    public Integer getIdComida() { return idComida; }
    public void setIdComida(Integer idComida) { this.idComida = idComida; }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }

    public TamanoPorcion getTamanoPorcion() { return tamanoPorcion; }
    public void setTamanoPorcion(TamanoPorcion tamanoPorcion) { this.tamanoPorcion = tamanoPorcion; }

    public List<ComplementoPedidoDTO> getComplementos() { return complementos; }
    public void setComplementos(List<ComplementoPedidoDTO> complementos) { this.complementos = complementos; }

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }

    public List<ComplementoSwapPedidoDTO> getSwaps() { return swaps; }
    public void setSwaps(List<ComplementoSwapPedidoDTO> swaps) {
        this.swaps = swaps != null ? swaps : new ArrayList<>();
    }
}
