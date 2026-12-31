package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Registra la sustitución de un complemento predeterminado dentro de una línea de pedido.
 *
 * <p>Cuando una {@link Comida} tiene {@code permiteSwapPredeterminados = true}, el cliente
 * puede reemplazar un complemento predeterminado por otro activo del mismo
 * {@code grupoComplemento}. Esta entidad persiste esa elección y el precio que pagó.</p>
 *
 * <p>Relaciones:
 * <ul>
 *   <li>{@code @ManyToOne} LAZY a {@link ComidaPedido} — línea de comida a la que pertenece el swap.</li>
 *   <li>{@code @ManyToOne} LAZY a {@link Complemento} (original) — predeterminado que se cambió.</li>
 *   <li>{@code @ManyToOne} LAZY a {@link Complemento} (elegido) — complemento que el cliente eligió.</li>
 * </ul>
 * </p>
 *
 * <p>Se elimina en cascada si se borra la {@link ComidaPedido} padre (ON DELETE CASCADE en BD).
 * Los complementos referenciados no pueden eliminarse mientras existan swaps que los usen
 * (ON DELETE RESTRICT).</p>
 */
@Entity
@Table(name = "swap_complemento_comida_pedido")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SwapComplementoComidaPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_swap")
    private Integer idSwap;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_comida_pedido")
    private ComidaPedido comidaPedido;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_complemento_original")
    private Complemento complementoOriginal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_complemento_elegido")
    private Complemento complementoElegido;

    /** Snapshot del precioExtra del complemento elegido al momento del pedido. */
    @Column(name = "precio_unitario", precision = 8, scale = 2, nullable = false)
    private BigDecimal precioUnitario;
}
