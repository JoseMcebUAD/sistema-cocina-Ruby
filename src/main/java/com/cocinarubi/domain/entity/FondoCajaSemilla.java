package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Valor semilla del fondo inicial de caja.
 * Capa: Entity — singleton (siempre id=1); se usa como prellenado cuando no hay fondo del día anterior.
 */
@Entity
@Table(name = "fondo_caja_semilla")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FondoCajaSemilla {

    @Id
    @Column(name = "id")
    private Integer id;

    @Column(name = "monto", nullable = false, precision = 10, scale = 2)
    private BigDecimal monto;
}
