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

    /**
     * Teléfono de contacto, opcional (CA6 de la HU23).
     *
     * <p>El formulario de login lo ofrece para que el cliente complete el dato sin
     * tener que entrar a editar su cuenta aparte: muchos se registran sin teléfono
     * y la cocina lo necesita para avisar de la entrega. Si viene en blanco no se
     * toca lo que la cuenta ya tenía — un login no es forma de borrar un dato.
     *
     * <p>El tope refleja el ancho de {@code cuenta_cliente_web.telefono},
     * VARCHAR(30). Sin él, un valor más largo rompía el login con un 500 porque
     * MySQL corre en {@code STRICT_TRANS_TABLES} y no trunca.</p>
     */
    @Size(max = 30, message = "El teléfono no puede exceder 30 caracteres")
    private String telefono;
}
