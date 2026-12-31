package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.TipoComida;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * Platillo del menú principal de Cocina rubi.
 *
 * <p>Cada comida puede servirse en dos tamaños: media porción ({@code precio_media})
 * o porción entera ({@code precio_entera}). El campo {@code destacado} permite
 * que el operador priorice visualmente ciertos platillos en el carrito web.</p>
 *
 * <p>El {@code uuid_comida} es el identificador público que se usa en el menú web
 * (en lugar del {@code id_comida} interno) para evitar exponer secuencias de DB.</p>
 *
 * <p>Relaciones salientes: ninguna. Es referenciada por {@link ComidaPedido},
 * {@link Basico} e {@link InventarioComida}.</p>
 */
@Entity
@Table(name = "comida")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Comida {


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_comida")
    private Integer idComida;

    @Column(name = "uuid_comida")
    private String uuidComida;

    @Column(name = "nombre_comida")
    private String nombreComida;

    @Column(name = "descripcion", length = 400)
    private String descripcion;

    @Column(name = "precio_media")
    private BigDecimal precioMedia;

    @Column(name = "precio_entera")
    private BigDecimal precioEntera;

    @Enumerated(EnumType.STRING)
    @Column(name = "estatus")
    private Estatus estatus;

    @Column(name = "destacado")
    private boolean destacado;

    @Column(name = "limite_complemento")
    private Integer limiteComplemento;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_comida")
    private TipoComida tipoComida;

    @Column(name = "descuento_activo")
    private boolean descuentoActivo;

    @Column(name = "descripcion_descuento", length = 400)
    private String descripcionDescuento;

    @Column(name = "precio_descuento")
    private BigDecimal precioDescuento;


    // Permite al cliente intercambiar los complementos predeterminados por otros del mismo grupo
    @Column(name = "permite_swap_predeterminados")
    private boolean permiteSwapPredeterminados;

    @Builder.Default
    @OneToMany(mappedBy = "comida", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<ComplementoPredeterminadoComida> complementosPredeterminados = new java.util.ArrayList<>();

}
