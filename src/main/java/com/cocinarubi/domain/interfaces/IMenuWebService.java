package com.cocinarubi.domain.interfaces;

import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.presentation.dto.response.MenuWebResponseDTO;
import com.cocinarubi.presentation.dto.response.OfertaMenuDTO;

import java.util.List;

/**
 * Contrato del servicio de menú web.
 * Agrega todas las secciones del menú en una sola consulta optimizada.
 * Capa: Service.
 */
public interface IMenuWebService {

    /**
     * Retorna todas las secciones del menú web con ítems en estatus DISPONIBLE.
     * Las categorías sin productos disponibles no aparecen en la respuesta.
     */
    MenuWebResponseDTO getMenu();

    /**
     * Retorna las ofertas activas disponibles.
     * Si {@code tipoPedido} es {@code null}, se devuelven todas las ofertas activas
     * (sin importar la restricción); el consumidor decide si aplicarla. Si viene
     * informado, filtra por él: ofertas con {@code tiposPedidoRestriccion} vacío
     * aplican a cualquier tipo.
     */
    List<OfertaMenuDTO> getOfertasParaWeb(TipoPedido tipoPedido);
}
