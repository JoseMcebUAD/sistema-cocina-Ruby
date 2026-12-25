package com.cocinarubi.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * DTO de request para un swap de complemento predeterminado en una línea de comida.
 *
 * <p>El cliente envía este objeto cuando elige un complemento diferente al predeterminado
 * en una {@link com.cocinarubi.domain.entity.Comida} con
 * {@code permiteSwapPredeterminados = true}. El backend valida que ambos complementos
 * pertenezcan al mismo {@code grupoComplemento} antes de persistir la sustitución.</p>
 */
public class ComplementoSwapPedidoDTO {

    @NotNull(message = "El id del complemento predeterminado no puede ser nulo")
    @Positive(message = "El id del complemento predeterminado debe ser mayor a cero")
    @JsonProperty("idComplementoPredeterminado")
    private Integer idComplementoPredeterminado;

    @NotNull(message = "El id del complemento elegido no puede ser nulo")
    @Positive(message = "El id del complemento elegido debe ser mayor a cero")
    @JsonProperty("idComplementoElegido")
    private Integer idComplementoElegido;

    public ComplementoSwapPedidoDTO() {}

    public ComplementoSwapPedidoDTO(Integer idComplementoPredeterminado, Integer idComplementoElegido) {
        this.idComplementoPredeterminado = idComplementoPredeterminado;
        this.idComplementoElegido = idComplementoElegido;
    }

    public Integer getIdComplementoPredeterminado() { return idComplementoPredeterminado; }
    public void setIdComplementoPredeterminado(Integer idComplementoPredeterminado) {
        this.idComplementoPredeterminado = idComplementoPredeterminado;
    }

    public Integer getIdComplementoElegido() { return idComplementoElegido; }
    public void setIdComplementoElegido(Integer idComplementoElegido) {
        this.idComplementoElegido = idComplementoElegido;
    }
}
