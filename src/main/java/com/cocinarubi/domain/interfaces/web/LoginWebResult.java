package com.cocinarubi.domain.interfaces.web;

import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;

/**
 * Resultado del login web de cuenta.
 *
 * <p>El {@code tokenPlano} viaja solo por cookie {@code HttpOnly Secure};
 * jamas debe incluirse en el body de la respuesta ni loggearse.
 */
public record LoginWebResult(RegistroWebResponseDTO cuenta, String tokenPlano) {}
