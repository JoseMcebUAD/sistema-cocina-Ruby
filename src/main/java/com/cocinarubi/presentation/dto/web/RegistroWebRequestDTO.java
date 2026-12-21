package com.cocinarubi.presentation.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * DTO de entrada para POST /web/cuenta/registro.
 * Capa: DTO request — datos que envía el cliente web al registrarse.
 */
@Data
public class RegistroWebRequestDTO {

    @NotBlank(message = "El UUID del cliente es obligatorio")
    private String uuidCliente;

    @NotBlank(message = "El correo es obligatorio")
    @Email(message = "El correo no tiene formato válido")
    private String correo;

    @NotBlank(message = "La contraseña es obligatoria")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String password;

    private String nombre;

    /**
     * Snapshot de los datos que el cliente ya tenía como invitado (HU22 CA3).
     * Los tres son opcionales: se registra igual sin haber cargado nada.
     * Los límites acompañan al ancho de las columnas para que un valor largo
     * devuelva 400 y no reviente con un error de truncado en la base.
     */
    @Size(max = 30, message = "El teléfono no puede exceder 30 caracteres")
    private String telefono;

    @Size(max = 255, message = "La dirección no puede exceder 255 caracteres")
    private String direccion;

    /**
     * Carrito del invitado serializado por el front como {@code { items, ofertas }}.
     * El backend no lo parsea. El tope deja margen de sobra para un carrito real
     * (unos pocos KB) sin llegar al límite de la columna TEXT.
     */
    @Size(max = 15000, message = "El carrito guardado es demasiado grande")
    private String carritoActivo;
}
