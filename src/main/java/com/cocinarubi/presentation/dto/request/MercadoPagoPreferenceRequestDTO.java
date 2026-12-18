package com.cocinarubi.presentation.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request del canal web para crear una preference de MercadoPago sobre un pedido
 * existente. El monto se calcula server-side desde {@code pedido.precioFinalOrden};
 * el front nunca lo envia.
 */
@Getter
@Setter
@NoArgsConstructor
public class MercadoPagoPreferenceRequestDTO {

    @NotNull(message = "El idPedido es obligatorio")
    @Positive(message = "El idPedido debe ser positivo")
    private Integer pedidoId;
}
