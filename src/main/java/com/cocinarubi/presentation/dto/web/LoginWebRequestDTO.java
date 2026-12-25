package com.cocinarubi.presentation.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * DTO de entrada para POST /web/cuenta/login.
 * Capa: DTO request — credenciales del cliente web para autenticarse.
 */
@Data
public class LoginWebRequestDTO {

    @NotBlank(message = "El correo es obligatorio")
    @Email(message = "El correo no tiene formato válido")
    private String correo;

    @NotBlank(message = "La contraseña es obligatoria")
    private String password;

    /** UUID del dispositivo; si viene, se reclaman sus pedidos previos para la cuenta al autenticarse. */
    private String uuidCliente;

    /** Teléfono opcional; si la cuenta aún no tiene uno, se guarda al autenticarse (CA6). */
    @Size(max = 20, message = "El teléfono no puede superar 20 caracteres")
    private String telefono;
}
