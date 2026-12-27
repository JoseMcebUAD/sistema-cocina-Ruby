package com.cocinarubi.presentation.dto.web;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RutaWebResponseDTO {

    private int idRuta;
    private String uuidRuta;
    private String nombre;
    private boolean active;
    private BigDecimal tarifaEnvio;
    private Integer idOrdenRuta;

    /** Inicio de la ventana horaria de reparto del grupo (OrdenRuta). Null si no tiene grupo asignado. */
    private LocalTime horaLlegadaDesde;

    /** Fin de la ventana horaria de reparto del grupo (OrdenRuta). Null si no tiene grupo asignado. */
    private LocalTime horaLlegadaHasta;

    /**
     * Minutos estimados de reparto del grupo (OrdenRuta). Null si no tiene grupo asignado.
     *
     * <p>El dato ya vivia en {@code orden_ruta} y el front ya lo tenia tipado, pero el DTO no lo
     * mandaba: el carrito mostraba un estimado calculado a mano segun la hora del dia, el mismo
     * para todas las zonas. Con este campo el cliente ve el tiempo real de su zona.
     */
    private Integer tiempoEstimadoMin;
}
