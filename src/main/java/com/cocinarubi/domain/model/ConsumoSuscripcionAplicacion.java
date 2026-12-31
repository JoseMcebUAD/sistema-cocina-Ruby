package com.cocinarubi.domain.model;

import com.cocinarubi.domain.entity.ComidaPedido;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Una línea de pedido que la suscripción cubre, resuelta en memoria antes de
 * persistir nada. Es el análogo de {@link OfertaAplicacion} para las suscripciones.
 *
 * <p>Se trabaja con la {@link ComidaPedido} y no con su id porque en el alta la
 * línea todavía no tiene uno: el id aparece recién tras el flush de la fase 1, y
 * es ahí donde {@code PedidoSuscripcionService.guardar} arma las filas definitivas.</p>
 *
 * <p>Capa: Model — objeto de dominio en memoria, no se persiste.</p>
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
public class ConsumoSuscripcionAplicacion {

    /** Suscripción que paga esta línea. */
    private SuscripcionSemanal suscripcion;

    /** Línea cubierta. */
    private ComidaPedido comidaPedido;

    /** Medias comidas cubiertas: nunca más que la cantidad de la línea ni que el cupo. */
    private int unidades;

    /** Snapshot de {@code comida.precioMedia * unidades}. */
    private BigDecimal montoCubierto;
}
