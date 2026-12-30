package com.cocinarubi.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * Permite indicar explícitamente qué oferta se aplica y qué productos del pedido entran en ella.
 * Usada tanto por COCINA (selección del operador) como por WEB (selección del cliente en el modal).
 * Se envía dentro de {@code PedidoRequestDTO.ofertas}.
 */
public class OfertaCocinaPedidoDTO {

    @NotNull(message = "El id de oferta no puede ser nulo")
    @Positive(message = "El id de oferta debe ser positivo")
    @JsonProperty("idOferta")
    private Integer idOferta;

    @Valid
    @NotEmpty(message = "La oferta debe especificar al menos una línea de producto")
    @JsonProperty("lineas")
    private List<LineaCocinaPedidoDTO> lineas = new ArrayList<>();

    /**
     * Indicación del cliente para la oferta completa («sin cebolla»). Opcional:
     * la app de cocina no lo manda y el cliente que no escribe nada tampoco, así
     * que llega {@code null} y la oferta se guarda igual que antes.
     *
     * <p>Es el único campo que el modal de un combo deja personalizar, y hasta
     * la corrección del bug #156 el carrito web lo descartaba antes de armar el
     * payload.</p>
     */
    @Size(max = 150, message = "La nota de la oferta no puede exceder 150 caracteres")
    @JsonProperty("nota")
    private String nota;

    public OfertaCocinaPedidoDTO() {}

    public Integer getIdOferta() { return idOferta; }
    public void setIdOferta(Integer idOferta) { this.idOferta = idOferta; }

    public List<LineaCocinaPedidoDTO> getLineas() { return lineas; }
    public void setLineas(List<LineaCocinaPedidoDTO> lineas) {
        this.lineas = lineas != null ? lineas : new ArrayList<>();
    }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
