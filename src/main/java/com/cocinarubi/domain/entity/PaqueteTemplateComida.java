package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.CategoriaProducto;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

/**
 * Línea de composición de un {@link PaqueteTemplate}. El par
 * ({@code tipoProducto}, {@code idProducto}) es un discriminador polimórfico
 * contra una fila de {@code comida}, {@code desayuno}, {@code complemento} o
 * {@code producto_cocina} (mismo patrón que {@link ComboProducto}).
 *
 * <p>Capa: Entity — persistencia.</p>
 */
@Entity
@Table(name = "paquete_template_comida",
       uniqueConstraints = @UniqueConstraint(name = "uq_paquete_template_comida",
               columnNames = {"id_paquete_template", "tipo_producto", "id_producto"}))
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaqueteTemplateComida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_paquete_template_comida")
    private Integer idPaqueteTemplateComida;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_paquete_template")
    private PaqueteTemplate paqueteTemplate;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_producto", nullable = false, length = 20)
    private CategoriaProducto tipoProducto;

    @Column(name = "id_producto", nullable = false)
    private Integer idProducto;

    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;
}
