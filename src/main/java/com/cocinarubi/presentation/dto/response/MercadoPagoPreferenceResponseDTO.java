package com.cocinarubi.presentation.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Response del endpoint {@code POST /web/pagos/mercadopago/preference}.
 * Contiene lo minimo que necesita el front para redirigir al Checkout Pro:
 * el {@code initPoint} (URL de prod) y el {@code sandboxInitPoint} (URL de sandbox).
 * El front usa {@code initPoint} salvo que este corriendo contra credenciales de prueba.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MercadoPagoPreferenceResponseDTO {

    private String preferenceId;
    private String initPoint;
    private String sandboxInitPoint;
}
