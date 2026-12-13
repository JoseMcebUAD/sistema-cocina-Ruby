package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FondoCajaResponseDTO(
        Integer idFondoCaja,
        LocalDate fecha,
        BigDecimal monto,
        boolean registrado
) {}
