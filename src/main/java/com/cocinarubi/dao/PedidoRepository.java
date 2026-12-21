package com.cocinarubi.dao;

import com.cocinarubi.DBConstants;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.domain.entity.Pedido;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface PedidoRepository extends JpaRepository<Pedido, Integer> {

    @Override
    @Query("SELECT p FROM Pedido p ORDER BY p.fechaExpedicionPedido DESC")
    List<Pedido> findAll();

    /**
     * Lista de pedidos para la vista de cocina de la app mobile.
     * Excluye pedidos de MERCADO_PAGO con {@code pagado = false}: el pedido se crea
     * antes de redirigir al checkout de MP, por lo que puede existir sin pago confirmado.
     * La cocina los ve recién cuando el webhook de MP marca {@code pagado = true} y
     * {@code PedidoWebActualizadoEvent} refresca la lista via STOMP.
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE NOT (p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                       AND p.pagado = false)
            ORDER BY p.fechaExpedicionPedido DESC
            """)
    List<Pedido> findAllParaCocina();

    /*SOCKETS */

    /**
     * Pedidos sin imprimir del canal indicado que ya pasaron la ventana de prórroga.
     * Filtra {@code confirmadoCocinaEn IS NOT NULL} para que los pedidos WEB todavía
     * editables (dentro de los 3 min) no aparezcan en el dashboard de cocina.
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE p.pedidoCreadoDesde = :creadoDesde
              AND p.impreso = false
              AND p.confirmadoCocinaEn IS NOT NULL
            """)
    List<Pedido> findByPedidoCreadoDesdeAndImpresoFalse(
            @Param("creadoDesde") PedidoCreadoDesde pedidoCreadoDesde);

    /**
     * Pedidos WEB que siguen dentro de la ventana de prórroga pero cuyo límite ya expiró.
     * Alimenta al {@code VentanaConfirmacionScheduler} para confirmarlos en batch a cocina.
     *
     * <p>Compara contra {@code fechaInicioVentana} (HU33): para pedidos no-MP coincide con
     * {@code fechaExpedicionPedido}; para {@code MERCADO_PAGO} se setea recién cuando el
     * webhook approved confirma el pago. Pedidos MP con {@code fechaInicioVentana IS NULL}
     * (sin pagar) quedan excluidos por el filtro IS NOT NULL — evita que un cliente que
     * abandona el Checkout Pro consuma inventario de cocina.</p>
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE p.pedidoCreadoDesde = :creadoDesde
              AND p.confirmadoCocinaEn IS NULL
              AND p.fechaInicioVentana IS NOT NULL
              AND p.fechaInicioVentana <= :limite
            """)
    List<Pedido> findVentanaExpirada(
            @Param("creadoDesde") PedidoCreadoDesde pedidoCreadoDesde,
            @Param("limite") LocalDateTime limite);

    /**
     * Marca el pedido como impreso solo si aún no lo estaba (impreso = false).
     * Retorna el número de filas afectadas: 1 si se otorgó el cambio, 0 si ya estaba impreso.
     * El WHERE impreso = false garantiza atomicidad bajo concurrencia sin bloqueos explícitos.
     */
    @Modifying
    @Query("UPDATE Pedido p SET p.impreso = true WHERE p.idPedido = :id AND p.impreso = false")
    int marcarImpresoSiNoImpreso(@Param("id") int id);

    /**
     * Conteo del dashboard mobile: solo pedidos ya confirmados a cocina
     * ({@code confirmadoCocinaEn IS NOT NULL}). Los que todavía están en la
     * ventana de prórroga no se cuentan, igual que no se muestran.
     */
    @Query("""
            SELECT COUNT(p) FROM Pedido p
            WHERE p.pedidoCreadoDesde = :creadoDesde
              AND p.impreso = false
              AND p.confirmadoCocinaEn IS NOT NULL
              AND p.fechaExpedicionPedido BETWEEN :desde AND :hasta
            """)
    long countByPedidoCreadoDesdeAndImpresoFalseAndFechaExpedicionPedidoBetween(
            @Param("creadoDesde") PedidoCreadoDesde pedidoCreadoDesde,
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta);

    /**
     * Historial paginado de pedidos del cliente invitado (identificado solo por uuidCliente).
     * Alimenta GET /web/pedidos. Orden: fecha de expedición descendente.
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE p.uuidCliente = :uuidCliente
            ORDER BY p.fechaExpedicionPedido DESC, p.idPedido DESC
            """)
    Page<Pedido> findPorUuidClientePaginado(
            @Param("uuidCliente") String uuidCliente,
            Pageable pageable);

    /**
     * Asocia en bloque los pedidos de un dispositivo a una cuenta web recién creada o autenticada.
     * La condición {@code AND idUsuarioWeb IS NULL} garantiza que pedidos ya reclamados por otra
     * cuenta no se reasignen (CA3 de HU69).
     */
    @Modifying
    @Transactional
    @Query("UPDATE Pedido p SET p.idUsuarioWeb = :idUsuarioWeb WHERE p.uuidCliente = :uuidCliente AND p.idUsuarioWeb IS NULL")
    int asociarPedidosAUsuarioWeb(@Param("uuidCliente") String uuidCliente,
                                  @Param("idUsuarioWeb") Integer idUsuarioWeb);

    /**
     * Historial combinado: retorna pedidos del dispositivo O de la cuenta (para clientes ya registrados).
     * Usar {@code DISTINCT} para evitar duplicados si un pedido coincide en ambas columnas.
     */
    @Query("""
            SELECT DISTINCT p FROM Pedido p
            WHERE p.uuidCliente = :uuidCliente OR p.idUsuarioWeb = :idUsuarioWeb
            ORDER BY p.fechaExpedicionPedido DESC
            """)
    List<Pedido> findPorUuidClienteOIdUsuarioWeb(@Param("uuidCliente") String uuidCliente,
                                                  @Param("idUsuarioWeb") Integer idUsuarioWeb,
                                                  Pageable pageable);

    @Query("""
            SELECT p FROM Pedido p
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
              AND (:tipoPedido IS NULL OR p.tipoPedido = :tipoPedido)
              AND (:creadoDesde IS NULL OR p.pedidoCreadoDesde = :creadoDesde)
              AND (:pagado IS NULL OR p.pagado = :pagado)
            ORDER BY p.fechaExpedicionPedido DESC
            """)
    Page<Pedido> findByFiltros(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("tipoPedido") DBConstants.TipoPedido tipoPedido,
            @Param("creadoDesde") DBConstants.PedidoCreadoDesde creadoDesde,
            @Param("pagado") Boolean pagado,
            Pageable pageable
    );
}
