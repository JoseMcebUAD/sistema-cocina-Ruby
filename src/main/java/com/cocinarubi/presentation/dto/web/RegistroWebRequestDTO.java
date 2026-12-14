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
}
