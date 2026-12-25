package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.Estatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Acompañamiento opcional o incluido que se puede agregar a una comida.
 *
 * <p>Un complemento puede ser gratuito ({@code precio_extra = 0}) o tener costo
 * adicional. El flag {@code cobrarSiempre} indica que debe cobrarse incluso cuando
 * la comida forma parte de un paquete {@link Basico}; sin él, los complementos
 * incluidos en el básico no generan cargo extra.</p>
 *
 * <p>El {@code uuid_complemento} es el identificador público para el menú web.</p>
 *
 * <p>Relaciones salientes: ninguna. Referenciado por {@link BasicoComplemento}
 * y {@link ComplementoComidaPedido}.</p>
 */
@Entity
@Table(name = "complemento")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Complemento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_complemento")
    private Integer idComplemento;

    @Column(name = "uuid_complemento")
    private String uuidComplemento;

    @Column(name = "nombre_complemento")
    private String nombreComplemento;

    @Column(name = "descripcion", length = 400)
    private String descripcion;

    @Column(name = "precio_extra")
    private BigDecimal precioExtra;

    @Enumerated(EnumType.STRING)
    @Column(name = "estatus")
    private Estatus estatus;

    @Column(name = "destacado")
    private boolean destacado;

    @Column(name = "cobrar_siempre")
    private boolean cobrarSiempre;

    // Etiqueta de agrupación para habilitar el swap en comidas con permiteSwapPredeterminados
    @Column(name = "grupo_complemento", length = 100)
    private String grupoComplemento;
}
