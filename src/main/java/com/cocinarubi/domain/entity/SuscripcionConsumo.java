package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Registro de cuánto descontó una {@link SuscripcionSemanal} en un {@link Pedido}
 * concreto. Es el equivalente de {@link OfertaPedido} para las suscripciones: sin
 * estas filas la suscripción se vendía pero no se consumía, y el cupo diario no
 * tenía contra qué contarse.
 *
 * <p>Hay una fila por línea de comida cubierta, no una por pedido, porque el cupo
 * se gasta por media comida y el ticket necesita poder señalar qué línea quedó
 * cubierta.</p>
 *
 * <p>{@code montoCubierto} es un snapshot de {@code comida.precioMedia} al momento
 * del pedido, por la misma razón que {@link OfertaPedido#getAhorro()}: si mañana
 * cambia el precio del catálogo, lo que se le descontó a este cliente no se mueve.</p>
 *
 * <p>Capa: Entity — persistencia.</p>
 */
@Entity
@Table(name = "suscripcion_consumo")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SuscripcionConsumo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_suscripcion_consumo")
    private Integer idSuscripcionConsumo;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_suscripcion_semanal")
    private SuscripcionSemanal suscripcionSemanal;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_pedido")
    private Pedido pedido;

    /**
     * Línea cubierta. Nullable porque en el alta el consumo se arma antes del
     * flush que le da id a la línea; se completa en la fase 2 de
     * {@code PedidoService.save}, igual que {@code OfertaPedidoLinea}.
     */
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_comida_pedido")
    private ComidaPedido comidaPedido;

    /**
     * Día al que se imputa el cupo, en {@code America/Merida}. No se deriva de
     * {@code creado_en} a propósito: el día del negocio se calcula con la zona de
     * la cocina y no con la del servidor (fue el bug de la card #81).
     */
    @Column(name = "fecha_consumo", nullable = false)
    private LocalDate fechaConsumo;

    @Column(name = "unidades", nullable = false)
    private Integer unidades;

    @Column(name = "monto_cubierto", nullable = false, precision = 10, scale = 2)
    private BigDecimal montoCubierto;

    @Column(name = "creado_en", nullable = false, insertable = false, updatable = false)
    private LocalDateTime creadoEn;
}
