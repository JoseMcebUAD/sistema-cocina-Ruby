package com.cocinarubi.presentation.dto.web;

import lombok.Builder;
import lombok.Data;

/**
 * DTO de salida para POST /web/cuenta/registro.
 * Capa: DTO response — datos públicos de la cuenta recién creada.
 */
@Data
@Builder
public class RegistroWebResponseDTO {

    private Integer idCuentaClienteWeb;
    private String correo;
    private String nombre;
}
