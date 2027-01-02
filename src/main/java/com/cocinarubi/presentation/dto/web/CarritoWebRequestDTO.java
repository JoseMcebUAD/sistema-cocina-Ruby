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
     * {@code { items, ofertas, datosContacto, datosEntrega, metadata }}.
     *
     * <p>El tope de 15 000 caracteres replica deliberadamente el de
     * {@link RegistroWebRequestDTO#carritoActivo}: ambos campos alimentan la misma
     * columna TEXT (~65 KB) y conviene que la validación 400 ocurra con el mismo
     * umbral en los dos caminos para no desplazar silenciosamente el límite si
     * uno cambia. Deja margen de sobra para un carrito real (unos pocos KB) sin
     * acercarse al límite físico de la columna.</p>
     */
    @NotBlank(message = "El carrito es obligatorio")
    @Size(max = 15000, message = "El carrito es demasiado grande")
    private String carrito;
}
