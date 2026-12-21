package com.cocinarubi.presentation.dto.web;

import lombok.Builder;
import lombok.Data;

/**
 * DTO de salida para POST /web/cuenta/registro y POST /web/cuenta/login.
 * Capa: DTO response — datos públicos de la cuenta.
 *
 * En el login los campos de snapshot viajan de vuelta para que el front restaure
 * contacto y carrito al entrar desde otro dispositivo (HU22 CA4). Son nullable:
 * una cuenta sin snapshot los devuelve en null y el front no pisa nada local.
 */
@Data
@Builder
public class RegistroWebResponseDTO {

    private Integer idCuentaClienteWeb;
    private String correo;
    private String nombre;
    private String telefono;
    private String direccion;
    private String carritoActivo;
}
