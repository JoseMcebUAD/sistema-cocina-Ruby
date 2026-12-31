package com.cocinarubi.presentation.dto.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * DTO de entrada para PATCH /web/carrito.
 * Capa: DTO request — snapshot del carrito del cliente web antes del checkout MP.
 *
 * <p>El backend trata {@code carrito} como blob opaco: lo guarda y lo devuelve
 * sin parsear. La validación estructural la hace el webhook de MP al construir
 * el Pedido tras aprobarse el pago.</p>
 */
@Data
public class CarritoWebRequestDTO {

    /**
     * Carrito serializado por el frontend como JSON opaco, típicamente
     * {@code { items, ofertas, datosContacto, datosEntrega, metadata }}. El tope
     * replica el de {@link RegistroWebRequestDTO#carritoActivo} y deja margen de
     * sobra para un carrito real sin llegar al límite de la columna TEXT.
     */
    @NotBlank(message = "El carrito es obligatorio")
    @Size(max = 15000, message = "El carrito es demasiado grande")
    private String carrito;
}
