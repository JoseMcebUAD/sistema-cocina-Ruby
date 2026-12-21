package com.cocinarubi.dao;

import com.cocinarubi.DBConstants;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.presentation.dto.response.EstadisticaRutaItemDTO;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Queries de agregación para el módulo de estadísticas.
 * Repositorio independiente sobre Pedido; no repite métodos de PedidoRepository.
 * Capa: DAO.
 */
public interface EstadisticasRepository extends JpaRepository<Pedido, Integer> {

    /**
     * Suma las tarifas de envío de pedidos con PedidoDomicilio (flujo WEB).
     * El JOIN a pedidoDomicilio actúa como filtro implícito de pedidos tipo DOMICILIO-WEB.
     */
    @Query("""
            SELECT COALESCE(SUM(pd.tarifa), 0)
            FROM Pedido p
            JOIN p.pedidoDomicilio pd
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
              AND (:tipoPedido IS NULL OR p.tipoPedido = :tipoPedido)
            """)
    BigDecimal findSumTarifaWeb(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("tipoPedido") DBConstants.TipoPedido tipoPedido
    );

    /**
     * Suma las tarifas de envío de pedidos con PedidoDomicilioCocina (flujo COCINA).
     * El JOIN actúa como filtro implícito de pedidos tipo DOMICILIO-COCINA.
     */
    @Query("""
            SELECT COALESCE(SUM(pdc.precioTarifa), 0)
            FROM Pedido p
            JOIN p.pedidoDomicilioCocina pdc
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
              AND (:tipoPedido IS NULL OR p.tipoPedido = :tipoPedido)
            """)
    BigDecimal findSumTarifaCocina(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("tipoPedido") DBConstants.TipoPedido tipoPedido
    );

    /**
     * Ingresos por ruta para pedidos WEB (PedidoDomicilio).
     * Cuando metodoPago es null se suma el monto recibido de cada pedido.
     * Cuando se filtra por TRANSFERENCIA, incluye también pedidos MERCADO_PAGO aprobados.
     * Aplica lógica de pago dividido para métodos tradicionales.
     */
    @Query("""
            SELECT new com.cocinarubi.presentation.dto.response.EstadisticaRutaItemDTO(
                r.idRuta,
                r.nombre,
                o.idOrdenRuta,
                r.tarifaEnvio,
                COALESCE(SUM(
                    CASE
                        WHEN p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                            THEN COALESCE(p.montoRecibido, p.precioFinalOrden)
                        WHEN p.metodoPagoSecundario IS NULL THEN p.precioFinalOrden
                        WHEN p.metodoPagoPrincipal = :metodoPago THEN COALESCE(p.pagoClientePrincipal, 0)
                        WHEN p.metodoPagoSecundario = :metodoPago THEN (p.precioFinalOrden - COALESCE(p.pagoClientePrincipal, 0))
                        ELSE p.precioFinalOrden
                    END
                ), 0)
            )
            FROM Pedido p
            JOIN p.pedidoDomicilio pd
            JOIN pd.ruta r
            LEFT JOIN r.ordenRuta o
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
              AND (:metodoPago IS NULL
                   OR p.metodoPagoPrincipal = :metodoPago
                   OR p.metodoPagoSecundario = :metodoPago
                   OR (p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                       AND p.pagado = true
                       AND :metodoPago = com.cocinarubi.DBConstants.MetodoPago.TRANSFERENCIA))
            GROUP BY r.idRuta, r.nombre, o.idOrdenRuta, r.tarifaEnvio
            ORDER BY o.idOrdenRuta ASC NULLS LAST
            """)
    List<EstadisticaRutaItemDTO> findIngresosPorRutaWeb(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("metodoPago") DBConstants.MetodoPago metodoPago
    );

    /**
     * Ingresos por ruta para pedidos COCINA (PedidoDomicilioCocina).
     * Misma lógica que findIngresosPorRutaWeb: incluye MERCADO_PAGO en bucket TRANSFERENCIA.
     */
    @Query("""
            SELECT new com.cocinarubi.presentation.dto.response.EstadisticaRutaItemDTO(
                r.idRuta,
                r.nombre,
                o.idOrdenRuta,
                r.tarifaEnvio,
                COALESCE(SUM(
                    CASE
                        WHEN p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                            THEN COALESCE(p.montoRecibido, p.precioFinalOrden)
                        WHEN p.metodoPagoSecundario IS NULL THEN p.precioFinalOrden
                        WHEN p.metodoPagoPrincipal = :metodoPago THEN COALESCE(p.pagoClientePrincipal, 0)
                        WHEN p.metodoPagoSecundario = :metodoPago THEN (p.precioFinalOrden - COALESCE(p.pagoClientePrincipal, 0))
                        ELSE p.precioFinalOrden
                    END
                ), 0)
            )
            FROM Pedido p
            JOIN p.pedidoDomicilioCocina pdc
            JOIN pdc.ruta r
            LEFT JOIN r.ordenRuta o
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
              AND (:metodoPago IS NULL
                   OR p.metodoPagoPrincipal = :metodoPago
                   OR p.metodoPagoSecundario = :metodoPago
                   OR (p.metodoPagoPrincipal = com.cocinarubi.DBConstants.MetodoPago.MERCADO_PAGO
                       AND p.pagado = true
                       AND :metodoPago = com.cocinarubi.DBConstants.MetodoPago.TRANSFERENCIA))
            GROUP BY r.idRuta, r.nombre, o.idOrdenRuta, r.tarifaEnvio
            ORDER BY o.idOrdenRuta ASC NULLS LAST
            """)
    List<EstadisticaRutaItemDTO> findIngresosPorRutaCocina(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("metodoPago") DBConstants.MetodoPago metodoPago
    );

    /**
     * Cuenta pedidos por ruta en el rango de fechas para pedidos del flujo WEB (PedidoDomicilio).
     * Columnas del Object[]: [0] idRuta (Integer), [1] conteo (Long). Agregada, sin N+1.
     */
    @Query("""
            SELECT r.idRuta, COUNT(p)
            FROM Pedido p
            JOIN p.pedidoDomicilio pd
            JOIN pd.ruta r
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
            GROUP BY r.idRuta
            """)
    List<Object[]> findConteosPedidosPorRutaWeb(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta
    );

    /**
     * Cuenta pedidos por ruta en el rango de fechas para pedidos del flujo COCINA (PedidoDomicilioCocina).
     * Columnas del Object[]: [0] idRuta (Integer), [1] conteo (Long). Agregada, sin N+1.
     */
    @Query("""
            SELECT r.idRuta, COUNT(p)
            FROM Pedido p
            JOIN p.pedidoDomicilioCocina pdc
            JOIN pdc.ruta r
            WHERE (:desde IS NULL OR p.fechaExpedicionPedido >= :desde)
              AND (:hasta IS NULL OR p.fechaExpedicionPedido <= :hasta)
            GROUP BY r.idRuta
            """)
    List<Object[]> findConteosPedidosPorRutaCocina(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta
    );

    /**
     * Cuenta pedidos e ingreso total agrupados por día de semana (DAYOFWEEK MySQL: 1=Dom, 2=Lun, …, 7=Sáb).
     * Columnas del Object[]: [0] dia_semana (Number 1-7), [1] cantidad_pedidos (Number), [2] ingreso (BigDecimal).
     */
    @Query(value = """
            SELECT DAYOFWEEK(p.fecha_expedicion_pedido) AS dia_semana,
                   COUNT(*)                              AS cantidad_pedidos,
                   SUM(p.precio_final_orden)             AS ingreso
            FROM pedido p
            WHERE (:desde IS NULL OR p.fecha_expedicion_pedido >= :desde)
              AND (:hasta IS NULL OR p.fecha_expedicion_pedido <= :hasta)
            GROUP BY dia_semana
            """, nativeQuery = true)
    List<Object[]> findVentasPorDiaSemana(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta
    );

    /**
     * Cuenta pedidos agrupados por franja horaria definida por segundosRango.
     * Columnas del Object[]: [0] slot_index (Number), [1] cantidad_pedidos (Number).
     * El slot_index se convierte a hora inicio/fin en el servicio.
     */
    @Query(value = """
            SELECT FLOOR(TIME_TO_SEC(TIME(p.fecha_expedicion_pedido)) / :segundosRango) AS slot_index,
                   COUNT(*) AS cantidad_pedidos
            FROM pedido p
            WHERE (:desde IS NULL OR p.fecha_expedicion_pedido >= :desde)
              AND (:hasta IS NULL OR p.fecha_expedicion_pedido <= :hasta)
            GROUP BY slot_index
            ORDER BY slot_index
            """, nativeQuery = true)
    List<Object[]> findVentasPorHorario(
            @Param("desde") LocalDateTime desde,
            @Param("hasta") LocalDateTime hasta,
            @Param("segundosRango") int segundosRango
    );
}
