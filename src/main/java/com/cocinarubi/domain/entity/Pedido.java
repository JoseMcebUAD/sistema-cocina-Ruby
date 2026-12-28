package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.DBConstants.TipoDescuento;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Aggregate root del sistema de órdenes. Registra toda venta del negocio.
 *
 * <p>Un pedido puede originarse desde el menú web ({@code WEB}) o ser creado
 * manualmente por un operador del dashboard ({@code COCINA}). Soporta tres
 * canales de entrega: recoger en tienda ({@code PICK_UP}), a domicilio
 * ({@code DOMICILIO}) o en mostrador ({@code MOSTRADOR}).</p>
 *
 * <p>El campo {@code impreso} controla la cola de tickets para la impresora
 * térmica ESC/POS (RF016/RF026). El campo {@code pago_cliente} permite calcular
 * el cambio cuando el método es {@code EFECTIVO}.</p>
 *
 * <p>La relación con {@link Cliente} es por {@code uuid_cliente} (VARCHAR, no INT),
 * lo que permite conservar el historial de pedidos aunque el cliente sea eliminado
 * (ON DELETE SET NULL).</p>
 *
 * <p>Relaciones hijas:
 * <ul>
 *   <li>{@link PedidoDomicilio} — datos de entrega (solo si tipo = DOMICILIO).</li>
 *   <li>{@link ComidaPedido} — líneas de platillos del menú principal.</li>
 *   <li>{@link DesayunoPedido} — líneas de platillos de desayuno.</li>
 *   <li>{@link ProductoCocinaPedido} — líneas de snacks, charolas y bebidas.</li>
 *   <li>{@link BasicoPedido} — líneas de paquetes básicos.</li>
 *   <li>{@link PedidoTarifaEspecial} — tarifas especiales aplicadas al momento de creación (solo DOMICILIO).</li>
 * </ul>
 * </p>
 *
 * <p>{@code tipoDescuento} registra qué regla de descuento automático se aplicó al pedido
 * ({@code null} = sin descuento). El valor {@code COMIDAS_DIEZ} indica que ≥ 12 comidas
 * MEDIA + FIJA recibieron $10 de descuento cada una; el monto por línea queda en
 * {@link ComidaPedido#getDescuentoAplicado()}.</p>
 */
@Entity
@Table(name = "pedido")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Pedido {


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pedido")
    private Integer idPedido;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago_principal")
    private MetodoPago metodoPagoPrincipal;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago_secundario")
    private MetodoPago metodoPagoSecundario;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_pedido")
    private TipoPedido tipoPedido;

    @Column(name = "fecha_expedicion_pedido")
    private LocalDateTime fechaExpedicionPedido;

    @Enumerated(EnumType.STRING)
    @Column(name = "pedido_creado_desde")
    private PedidoCreadoDesde pedidoCreadoDesde;

    @Column(name = "precio_final_orden")
    private BigDecimal precioFinalOrden;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_descuento")
    private TipoDescuento tipoDescuento;

    @Column(name = "pago_cliente_principal")
    private BigDecimal pagoClientePrincipal;

    @Column(name = "uuid_cliente", length = 45)
    private String uuidCliente;

    // Snapshot del nombre del cliente al momento del alta/edición. Para COCINA pick-up/mostrador
    // también vive en PedidoCocina.nombreCliente y para COCINA domicilio en RegistroCliente;
    // para WEB es la única copia inmutable (Cliente.nombre no sirve: es un cache por dispositivo
    // que se sobrescribe con cada pedido nuevo del mismo uuid).
    @Column(name = "nombre_cliente", length = 255)
    private String nombreCliente;

    @Column(name = "impreso")
    private boolean impreso;

    @Column(name = "pagado")
    private boolean pagado;

    @Column(name = "comentario")
    private String comentario;

    // Cuenta web que reclamó este pedido al registrarse o hacer login (nullable — invitados no tienen cuenta).
    @Column(name = "id_usuario_web")
    private Integer idUsuarioWeb;

    // Instante en que el pedido WEB pasó de la ventana de prórroga a cocina.
    // NULL mientras el cliente todavía puede editarlo; con valor queda "en cocina"
    // y lo recoge el dashboard mobile y la auto-impresión.
    @Column(name = "confirmado_cocina_en")
    private LocalDateTime confirmadoCocinaEn;

    // Instante en que arranca la ventana de 3 min de edición por parte del cliente.
    // - Pedidos no-MP: se setea en el save (coincide con fechaExpedicionPedido).
    // - Pedidos MERCADO_PAGO: NULL al crear, se setea cuando el webhook approved
    //   confirma el pago (MercadoPagoService.aplicarAprobacionPedido).
    // El scheduler VentanaConfirmacionScheduler compara contra este campo y
    // excluye los NULL — pedidos MP sin pagar nunca se bajan a cocina por tiempo.
    @Column(name = "fecha_inicio_ventana")
    private LocalDateTime fechaInicioVentana;

    // Monto neto recibido por el negocio. Para pedidos no-MP equivale a precioFinalOrden;
    // para MERCADO_PAGO se setea desde el webhook (monto_neto tras comisión de MP).
    // NULL mientras el pago MP no esté aprobado — las queries de caja usan SUM que ignora NULLs.
    @Column(name = "monto_recibido", precision = 10, scale = 2)
    private BigDecimal montoRecibido;


    @Builder.Default
    @OneToOne(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private PedidoDomicilio pedidoDomicilio = null;

    @Builder.Default
    @OneToOne(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private PedidoDomicilioCocina pedidoDomicilioCocina = null;

    @Builder.Default
    @OneToOne(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private PedidoCocina pedidoCocina = null;

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ComidaPedido> comidasPedido = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<DesayunoPedido> desayunosPedido = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ProductoCocinaPedido> productosCocina = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<BasicoPedido> basicosPedido = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<PedidoTarifaEspecial> tarifasEspeciales = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "pedido", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<OfertaPedido> ofertasPedido = new ArrayList<>();

    // -------------------------------------------------------------------------
    // Métodos helper para sincronización bidireccional
    // -------------------------------------------------------------------------

    public void addComidaPedido(ComidaPedido item) {
        item.setPedido(this);
        this.comidasPedido.add(item);
    }

    public void addDesayunoPedido(DesayunoPedido item) {
        item.setPedido(this);
        this.desayunosPedido.add(item);
    }

    public void addProductoCocinaPedido(ProductoCocinaPedido item) {
        item.setPedido(this);
        this.productosCocina.add(item);
    }

    public void addBasicoPedido(BasicoPedido item) {
        item.setPedido(this);
        this.basicosPedido.add(item);
    }

    public void addOfertaPedido(OfertaPedido item) {
        item.setPedido(this);
        this.ofertasPedido.add(item);
    }
}
