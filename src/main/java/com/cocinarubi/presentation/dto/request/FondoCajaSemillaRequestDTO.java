package com.cocinarubi.presentation.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record FondoCajaSemillaRequestDTO(
        @NotNull @Positive BigDecimal monto
) {}
