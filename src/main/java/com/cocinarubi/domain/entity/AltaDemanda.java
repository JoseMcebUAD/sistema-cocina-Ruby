package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Estado global del modo alta demanda. Singleton: siempre existe exactamente un registro (id = 1).
 * Capa: Entity — persiste el flag que bloquea nuevos pedidos web cuando la cocina está saturada.
 */
@Entity
@Table(name = "alta_demanda")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AltaDemanda {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_alta_demanda")
    private Integer idAltaDemanda;

    @Column(name = "activo", nullable = false)
    private boolean activo;

    @UpdateTimestamp
    @Column(name = "actualizado_en", nullable = false)
    private LocalDateTime actualizadoEn;
}
