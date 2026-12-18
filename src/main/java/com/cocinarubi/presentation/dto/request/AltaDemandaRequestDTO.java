package com.cocinarubi.presentation.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/**
 * Body del PATCH /alta-demanda. Recibe el estado deseado explícitamente (true = ON, false = OFF).
 */
@Getter
@Setter
public class AltaDemandaRequestDTO {

    @NotNull(message = "El campo activo es obligatorio")
    private Boolean activo;
}
