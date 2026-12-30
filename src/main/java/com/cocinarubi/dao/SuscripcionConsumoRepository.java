package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.SuscripcionConsumo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

/**
 * Acceso a {@link SuscripcionConsumo}: lo que una suscripción ya descontó.
 *
 * <p>Capa: DAO — persistencia.</p>
 */
@Repository
public interface SuscripcionConsumoRepository extends JpaRepository<SuscripcionConsumo, Integer> {

    /**
     * Unidades ya gastadas por la suscripción en un día, sin contar las del pedido
     * que se está editando.
     *
     * <p>{@code idPedidoExcluido} es lo que hace que editar un pedido dentro de la
     * ventana de 3 min no se cobre dos veces el cupo: al recalcular, lo que ese
     * mismo pedido había consumido no cuenta como gastado por otro. En el alta se
     * pasa un id que no existe (0) para no excluir nada.
     *
     * <p>{@code COALESCE} porque {@code SUM} sobre cero filas devuelve null y el
     * día sin consumo es el caso normal.
     */
    @Query("""
            SELECT COALESCE(SUM(sc.unidades), 0)
            FROM SuscripcionConsumo sc
            WHERE sc.suscripcionSemanal.idSuscripcionSemanal = :idSuscripcion
              AND sc.fechaConsumo = :fecha
              AND sc.pedido.idPedido <> :idPedidoExcluido
            """)
    int sumarUnidadesDelDia(@Param("idSuscripcion") Integer idSuscripcion,
                            @Param("fecha") LocalDate fecha,
                            @Param("idPedidoExcluido") Integer idPedidoExcluido);

    List<SuscripcionConsumo> findByPedidoIdPedido(Integer idPedido);

    /**
     * Borra lo que un pedido tenía registrado, para rehacerlo.
     *
     * <p>Es un delete en bloque y no el {@code deleteBy...} derivado a propósito:
     * el derivado carga las entidades y encola un {@code em.remove}, que Hibernate
     * ejecuta recién en el flush — después de los INSERT de las filas nuevas. Aunque
     * en la práctica no colisionan (unas se borran por PK vieja y otras se insertan
     * con id nuevo), depender de ese orden para algo que toca el cobro no vale la
     * pena. Con {@code flushAutomatically} el borrado sale antes de que se inserte
     * el consumo recalculado.</p>
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM SuscripcionConsumo sc WHERE sc.pedido.idPedido = :idPedido")
    void borrarPorPedido(@Param("idPedido") Integer idPedido);
}
