package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.Estatus;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Plantilla (template) de un paquete-subscripción semanal editable por el admin.
 * Al comprarse, genera un snapshot inmutable en {@link SuscripcionSemanal}
 * (ver {@link SuscripcionSemanalComida} para las comidas snap-shoteadas).
 *
 * <p>Los días habilitados se guardan como CSV de {@code DiaSemana}
 * (ej. {@code "LUN,MAR,MIE,JUE,VIE"}) para evitar una tabla hija extra.
 *
 * <p>Capa: Entity — persistencia.</p>
 */
@Entity
@Table(name = "paquete_template")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaqueteTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_paquete_template")
    private Integer idPaqueteTemplate;

    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "descripcion", length = 400)
    private String descripcion;

    @Column(name = "precio", nullable = false)
    private BigDecimal precio;

    @Column(name = "duracion_semanas", nullable = false)
    private int duracionSemanas;

    @Column(name = "dias_habilitados", nullable = false, length = 50)
    private String diasHabilitados;

    @Column(name = "comidas_por_dia", nullable = false)
    private int comidasPorDia;

    @Column(name = "fecha_inicio_opcional")
    private LocalDate fechaInicioOpcional;

    @Enumerated(EnumType.STRING)
    @Column(name = "estatus", nullable = false, length = 20)
    private Estatus estatus;

    // Cascade ALL + orphanRemoval: permite clear() + rebuild en update sin sync manual.
    @OneToMany(mappedBy = "paqueteTemplate",
               cascade = CascadeType.ALL,
               orphanRemoval = true,
               fetch = FetchType.LAZY)
    @Builder.Default
    private List<PaqueteTemplateComida> comidas = new ArrayList<>();

    public void addComida(PaqueteTemplateComida item) {
        item.setPaqueteTemplate(this);
        this.comidas.add(item);
    }
}
