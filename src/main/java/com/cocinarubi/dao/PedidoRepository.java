package com.cocinarubi.dao;

import com.cocinarubi.DBConstants;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.domain.entity.Pedido;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PedidoRepository extends JpaRepository<Pedido, Integer> {

    @Override
    @Query("SELECT p FROM Pedido p ORDER BY p.fechaExpedicionPedido DESC")
    List<Pedido> findAll();

    /**
     * Lista de pedidos para la vista de cocina de la app mobile.
     *
     * <p>Aplica dos filtros, cada uno respondiendo a un edge distinto:</p>
     * <ul>
     *   <li><b>MP sin pagar</b>: el pedido WEB con {@code MERCADO_PAGO} se crea
     *       antes del redirect a Checkout Pro, por lo que existe sin pago. La
     *       cocina lo ve recién cuando el webhook marca {@code pagado = true}.</li>
     *   <li><b>WEB en ventana de edición</b> (HU106 / card 106): los pedidos
     *       WEB con {@code confirmadoCocinaEn IS NULL} todavía están dentro de
     *       los 3 min de prórroga y el cliente puede editarlos. Hasta que el
     *       scheduler los selle no deben aparecer en cocina — evita la race
     *       entre aprobación MP y cierre de ventana (~30s).</li>
     * </ul>
     *
     * <p><b>Scope del filtro de ventana</b>: el {@code NOT (WEB AND NULL)} está
     * acotado al canal WEB intencionalmente. Los pedidos del canal COCINA
     * (creados por la jefa desde mobile) nunca pasan por
     * {@code PedidoWebService.confirmarACocina}, por lo que su
     * {@code confirmadoCocinaEn} queda NULL permanentemente; aplicar el filtro
     * sin acotar los ocultaría todos y la jefa no podría ver sus propios
     * pedidos. NO simplificar a {@code confirmadoCocinaEn IS NOT NULL} sin
     * repensar el flujo completo.</p>
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE NOT (p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                       AND p.pagado = false)
              AND NOT (p.pedidoCreadoDesde = com.cocinarubi.DBConstants.PedidoCreadoDesde.WEB
                       AND p.confirmadoCocinaEn IS NULL)
            ORDER BY p.fechaExpedicionPedido DESC
            """)
    List<Pedido> findAllParaCocina();

    /*SOCKETS */

    /**
     * Pedidos sin imprimir del canal indicado que ya pasaron la ventana de prórroga,
     * acotados al rango de fecha dado. Filtra {@code confirmadoCocinaEn IS NOT NULL}
     * para que los pedidos WEB todavía editables (dentro de los 3 min) no aparezcan
     * en el dashboard de cocina.
     *
     * <p>El rango se exige para alinear la lista con {@code count…Between}: sin él, el
     * snapshot del topic STOMP arrastraba pedidos sin imprimir de días anteriores y la
     * UI mostraba un total distinto al del badge.</p>
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE p.pedidoCreadoDesde = :creadoDesde
              AND p.impreso = false
              AND p.confirmadoCocinaEn IS NOT NULL
              AND p.fechaExpedicionPedido BETWEEN :desde AND :hasta
            """)
    List<Pedido> findByPedidoCreadoDesdeAndImpresoFalseAndFechaExpedicionPedidoBetween(
            @Param("creadoDesde") PedidoCreadoDesde pedidoCreadoDesde,
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta);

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
     * Pedidos MercadoPago abandonados: creados hace más de N horas, nunca
     * confirmados ni pagados, listos para limpieza automática. Alimenta a
     * {@code MercadoPagoAbandonadosScheduler}.
     *
     * <p>El filtro combinado garantiza que SOLO se eliminan registros
     * efectivamente huérfanos: MP ya expiró la preference a los 30 min y los
     * webhooks de confirmación reintentan por horas; 5h de margen deja fuera
     * cualquier pago aprobado tardíamente que aún esté en viaje.</p>
     */
    @Query("""
            SELECT p FROM Pedido p
            WHERE p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
              AND p.pagado = false
              AND p.confirmadoCocinaEn IS NULL
              AND p.fechaExpedicionPedido <= :limite
            """)
    List<Pedido> findMercadoPagoAbandonados(@Param("limite") LocalDateTime limite);

    /**
     * Marca el pedido como impreso solo si aún no lo estaba (impreso = false).
     * Retorna el número de filas afectadas: 1 si se otorgó el cambio, 0 si ya estaba impreso.
     * El WHERE impreso = false garantiza atomicidad bajo concurrencia sin bloqueos explícitos.
     */
    @Modifying
    @Query("UPDATE Pedido p SET p.impreso = true WHERE p.idPedido = :id AND p.impreso = false")
    int marcarImpresoSiNoImpreso(@Param("id") int id);

    /**
     * Carga un pedido con una selección de relaciones pre-fetched para el mapper
     * STOMP. Usado por el listener de {@code /pedido-web/lista} al construir los
     * deltas {@code NUEVO}/{@code ACTUALIZADO}.
     *
     * <p>El {@code @EntityGraph} pre-carga <b>una sola</b> colección {@code @OneToMany}
     * ({@code comidasPedido}, la de mayor peso) más las tres relaciones {@code @OneToOne}
     * del bloque de entrega. Las otras colecciones {@code @OneToMany} ({@code desayunosPedido},
     * {@code basicosPedido}, {@code productosCocina}, {@code tarifasEspeciales},
     * {@code ofertasPedido}) y las colecciones de segundo nivel
     * ({@code comidasPedido.complementos}, {@code basicosPedido.extras}) quedan LAZY y se
     * resuelven dentro de la sesión abierta por {@code @Transactional(readOnly=true)} del
     * caller.</p>
     *
     * <p><b>Por qué solo un bag</b>: {@code Pedido} tiene 6 {@code @OneToMany} mapeadas
     * como {@code List} en Java, lo que Hibernate trata como "bags". Hibernate rechaza
     * hacer {@code JOIN FETCH} sobre más de un bag en la misma JPQL ({@code MultipleBagFetchException}),
     * y aunque funcione para un solo row, genera un producto cartesiano que puede duplicar
     * ítems en la vista del operador. Cargar un solo bag evita el problema; para un único
     * pedido el costo total se reduce de ~N queries (sin EntityGraph) a ~5-6 queries
     * (una por tipo de colección restante), lo que es el perfil operativo esperado para
     * un delta puntual.</p>
     */
    @EntityGraph(attributePaths = {
            "comidasPedido",
            "pedidoDomicilio",
            "pedidoDomicilioCocina",
            "pedidoCocina"
    })
    @Query("SELECT p FROM Pedido p WHERE p.idPedido = :id")
    Optional<Pedido> findByIdConRelaciones(@Param("id") int id);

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
     * Historial combinado paginado: retorna pedidos del dispositivo O de la cuenta
     * (para clientes ya registrados). {@code DISTINCT} evita duplicados si un pedido
     * coincide en ambas columnas. La {@code countQuery} se declara explícitamente
     * porque Spring Data no puede derivarla desde un SELECT DISTINCT con ORDER BY.
     */
    @Query(value = """
            SELECT DISTINCT p FROM Pedido p
            WHERE p.uuidCliente = :uuidCliente OR p.idUsuarioWeb = :idUsuarioWeb
            ORDER BY p.fechaExpedicionPedido DESC, p.idPedido DESC
            """,
           countQuery = """
            SELECT COUNT(DISTINCT p) FROM Pedido p
            WHERE p.uuidCliente = :uuidCliente OR p.idUsuarioWeb = :idUsuarioWeb
            """)
    Page<Pedido> findPorUuidClienteOIdUsuarioWeb(@Param("uuidCliente") String uuidCliente,
                                                  @Param("idUsuarioWeb") Integer idUsuarioWeb,
                                                  Pageable pageable);

    /**
     * Busca el primer {@code idUsuarioWeb} no nulo ligado a este dispositivo.
     * Permite que {@code ClienteWebService} detecte si el cliente ya tiene cuenta
     * sin necesidad de guardar el vínculo en la entidad {@code Cliente}: basta con
     * que algún pedido del uuid haya sido reclamado por una cuenta via
     * {@code AsociarPedidosEvent}. Pageable se usa solo para limitar a 1 fila.
     */
    @Query("""
            SELECT p.idUsuarioWeb FROM Pedido p
            WHERE p.uuidCliente = :uuidCliente AND p.idUsuarioWeb IS NOT NULL
            ORDER BY p.idPedido DESC
            """)
    List<Integer> findIdUsuarioWebByUuidCliente(@Param("uuidCliente") String uuidCliente,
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
