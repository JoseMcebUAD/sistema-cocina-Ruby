package com.cocinarubi.presentation.dto.web;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de salida para GET /web/carrito.
 * Capa: DTO response — devuelve el carrito guardado tal cual lo mandó el frontend.
 *
 * <p>{@code carrito} es {@code null} cuando el cliente no tiene checkout MP en
 * vuelo. El frontend usa ese valor para decidir si restaurar un carrito pendiente
 * al volver a la app.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CarritoWebResponseDTO {
    private String carrito;
}
