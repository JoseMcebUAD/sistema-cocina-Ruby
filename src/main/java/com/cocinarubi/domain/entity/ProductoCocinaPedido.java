package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Línea de pedido para un snack, charola o bebida del catálogo de cocina.
 *
 * <p>A diferencia de {@link ComidaPedido}, este tipo de producto no tiene
 * porción media/entera, pero sí soporta {@code cantidad} (más de una unidad
 * del mismo producto en la misma línea). El {@code precio_unitario} se captura
 * al momento de la orden según si el pedido es a domicilio o no (RF05).</p>
 *
 * <p>Relaciones:
 * <ul>
 *   <li>{@code @ManyToOne} LAZY a {@link Pedido} — orden a la que pertenece.</li>
 *   <li>{@code @ManyToOne} LAZY a {@link ProductoCocina} — producto ordenado.</li>
 * </ul>
 * </p>
 */
@Entity
@Table(name = "producto_cocina_pedido")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductoCocinaPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_producto_cocina_pedido")
    private Integer idProductoCocinaPedido;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_pedido")
    private Pedido pedido;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_producto_cocina")
    private ProductoCocina productoCocina;

    @Column(name = "cantidad")
    private byte cantidad;

    @Column(name = "precio_unitario", precision = 5, scale = 2)
    private BigDecimal precioUnitario;

    @Column(name = "descuento")
    private boolean descuento;

    @Column(name = "precio_descuento", precision = 7, scale = 2)
    private BigDecimal precioDescuento;

    /**
     * Indicación del cliente para esta línea en concreto («sin queso»),
     * distinta del {@code comentario} del pedido, que habla de la entrega.
     * {@code null} cuando no escribió nada: la app de cocina no manda el campo
     * y los pedidos anteriores a la columna tampoco lo tienen.
     */
    @Column(name = "nota", length = 150)
    private String nota;
}
