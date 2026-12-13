package com.cocinarubi.presentation.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FondoCajaRequestDTO(
        @NotNull LocalDate fecha,
        @NotNull @Positive BigDecimal monto
) {}
