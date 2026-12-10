package com.cocinarubi.presentation.dto.response;

import lombok.*;

import java.math.BigDecimal;

/**
 * Ingreso agregado por ruta de reparto para el endpoint de estadísticas.
 * Capa: Response DTO — también se usa como proyección JPQL (constructor de 5 argumentos).
 * El conteo de pedidos ({@code numeroPedidos}) se setea en el servicio tras una query aparte.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EstadisticaRutaItemDTO {

    private Integer idRuta;
    private String nombre;
    private Integer idOrdenRuta;
    private BigDecimal tarifaEnvio;
    private BigDecimal ingresos;
    private long numeroPedidos;

    /**
     * Constructor usado por la proyección JPQL de {@code findIngresosPorRuta*()}.
     * {@code numeroPedidos} queda en 0 y se setea después en el servicio.
     */
    public EstadisticaRutaItemDTO(Integer idRuta, String nombre, Integer idOrdenRuta,
                                  BigDecimal tarifaEnvio, BigDecimal ingresos) {
        this.idRuta = idRuta;
        this.nombre = nombre;
        this.idOrdenRuta = idOrdenRuta;
        this.tarifaEnvio = tarifaEnvio;
        this.ingresos = ingresos;
    }

    /** Suma ingresos adicionales al fusionar resultados WEB + COCINA en el servicio. */
    public void addIngresos(BigDecimal extra) {
        this.ingresos = this.ingresos.add(extra);
    }
}
