package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.CategoriaProducto;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

/**
 * Snapshot inmutable de una comida incluida en una {@link SuscripcionSemanal}
 * al momento de compra. Clonar los nombres aquí evita que un rename posterior
 * en el catálogo altere la vista histórica del cliente (regla de HU02).
 *
 * <p>Capa: Entity — persistencia.</p>
 */
@Entity
@Table(name = "suscripcion_semanal_comida")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SuscripcionSemanalComida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_suscripcion_semanal_comida")
    private Integer idSuscripcionSemanalComida;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_suscripcion_semanal")
    private SuscripcionSemanal suscripcionSemanal;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_producto", nullable = false, length = 20)
    private CategoriaProducto tipoProducto;

    @Column(name = "id_producto", nullable = false)
    private Integer idProducto;

    @Column(name = "nombre_al_momento", nullable = false, length = 255)
    private String nombreAlMomento;

    @Column(name = "cantidad", nullable = false)
    private Integer cantidad;
}
