package com.cocinarubi.presentation.dto.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * DTO de entrada para POST /web/cuenta/reset-password.
 * Capa: DTO request — token de reset y nueva contraseña del cliente web.
 */
@Data
public class ResetPasswordWebRequestDTO {

    @NotBlank(message = "El token es obligatorio")
    private String token;

    @NotBlank(message = "La nueva contraseña es obligatoria")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String nuevaPassword;
}
