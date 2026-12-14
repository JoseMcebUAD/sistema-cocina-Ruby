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

    /*SOCKETS */

    List<Pedido> findByPedidoCreadoDesdeAndImpresoFalse(PedidoCreadoDesde pedidoCreadoDesde);

    /**
     * Marca el pedido como impreso solo si aún no lo estaba (impreso = false).
     * Retorna el número de filas afectadas: 1 si se otorgó el cambio, 0 si ya estaba impreso.
     * El WHERE impreso = false garantiza atomicidad bajo concurrencia sin bloqueos explícitos.
     */
    @Modifying
    @Query("UPDATE Pedido p SET p.impreso = true WHERE p.idPedido = :id AND p.impreso = false")
    int marcarImpresoSiNoImpreso(@Param("id") int id);

    long countByPedidoCreadoDesdeAndImpresoFalseAndFechaExpedicionPedidoBetween(
            PedidoCreadoDesde pedidoCreadoDesde, LocalDateTime desde, LocalDateTime hasta);

    /**
     * Página de pedidos filtrada por rango de fechas, tipo y origen.
     * Usada por VistaResumenPedidoService para construir el detalle completo en /metricas.
     */
    List<Pedido> findTop5ByUuidClienteOrderByFechaExpedicionPedidoDesc(String uuidCliente);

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
