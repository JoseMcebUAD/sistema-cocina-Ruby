package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;

public record FondoCajaSemillaResponseDTO(
        Integer id,
        BigDecimal monto
) {}
