package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.TamanoPorcion;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Línea de pedido para un platillo del menú principal.
 *
 * <p>Representa una unidad de {@link Comida} dentro de un {@link Pedido}.
 * Almacena el {@code precio_unitario} en el momento de la orden (precio histórico),
 * de modo que cambios futuros al catálogo no alteren registros pasados.</p>
 *
 * <p>El cliente puede agregar {@link ComplementoComidaPedido}s específicos para
 * esta línea, independientemente de los complementos de otras líneas del mismo pedido.</p>
 *
 * <p>{@code descuento=true} indica que se aplicó algún descuento a esta línea
 * (catálogo WEB, volumen automático o manual COCINA). En ese caso {@code precioDescuento}
 * es el precio efectivo que paga el cliente. Las líneas con {@code descuento=true} quedan
 * excluidas del descuento de volumen para evitar la acumulación de beneficios.</p>
 *
 * <p>Precio efectivo: {@code descuento ? precioDescuento : precioUnitario}.</p>
 *
 * <p>Relaciones:
 * <ul>
 *   <li>{@code @ManyToOne} LAZY a {@link Pedido} — orden a la que pertenece.</li>
 *   <li>{@code @ManyToOne} LAZY a {@link Comida} — platillo ordenado.</li>
 *   <li>{@code @OneToMany} LAZY a {@link ComplementoComidaPedido} — complementos de esta línea.</li>
 * </ul>
 * </p>
 */
@Entity
@Table(name = "comida_pedido")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ComidaPedido {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_comida_pedido")
    private Integer idComidaPedido;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_pedido")
    private Pedido pedido;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_comida")
    private Comida comida;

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

    @Enumerated(EnumType.STRING)
    @Column(name = "tamano_porcion")
    private TamanoPorcion tamanoPorcion;

    @Builder.Default
    @OneToMany(mappedBy = "comidaPedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("orden ASC")
    private List<ComplementoComidaPedido> complementos = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "comidaPedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<SwapComplementoComidaPedido> swaps = new ArrayList<>();

    public void addComplemento(ComplementoComidaPedido complemento) {
        complemento.setComidaPedido(this);
        this.complementos.add(complemento);
    }

    public void addSwap(SwapComplementoComidaPedido swap) {
        swap.setComidaPedido(this);
        this.swaps.add(swap);
    }
}
