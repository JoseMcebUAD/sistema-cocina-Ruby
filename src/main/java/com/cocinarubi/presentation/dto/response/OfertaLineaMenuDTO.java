package com.cocinarubi.presentation.dto.response;

/**
 * Representa una línea (slot) de una oferta para el menú web.
 * Incluye la descripción legible y el tipo de entidad para que el frontend
 * sepa qué sección del catálogo mostrar en el modal de selección (Web HU21).
 * Capa: DTO de respuesta — capa de presentación web.
 */
public class OfertaLineaMenuDTO {

    private int cantidad;
    private String descripcion;
    /**
     * Tipo de producto que acepta este slot: "COMIDA", "BASICO", "COMBO", "PRODUCTO_COCINA".
     * El frontend lo usa para filtrar el catálogo en el modal de selección.
     */
    private String tipoEntidad;
    /**
     * ID del producto específico cuando el modo es ESPECIFICO o POR_CATEGORIA.
     * Null para modos generales (BASICO_GENERAL, COMBO_GENERAL, etc.).
     * El frontend lo usa para pre-filtrar el listado a un único candidato o a una categoría.
     */
    private Integer idReferencia;
    /**
     * Solo cuando tipoEntidad="COMIDA": "FIJA" para Comida del Día, "ESPECIAL" para Comida Especial.
     * Null en cualquier otro tipo de slot.
     */
    private String tipoComidaFiltro;

    public OfertaLineaMenuDTO() {}

    public OfertaLineaMenuDTO(int cantidad, String descripcion,
                               String tipoEntidad, Integer idReferencia, String tipoComidaFiltro) {
        this.cantidad = cantidad;
        this.descripcion = descripcion;
        this.tipoEntidad = tipoEntidad;
        this.idReferencia = idReferencia;
        this.tipoComidaFiltro = tipoComidaFiltro;
    }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public String getTipoEntidad() { return tipoEntidad; }
    public void setTipoEntidad(String tipoEntidad) { this.tipoEntidad = tipoEntidad; }

    public Integer getIdReferencia() { return idReferencia; }
    public void setIdReferencia(Integer idReferencia) { this.idReferencia = idReferencia; }

    public String getTipoComidaFiltro() { return tipoComidaFiltro; }
    public void setTipoComidaFiltro(String tipoComidaFiltro) { this.tipoComidaFiltro = tipoComidaFiltro; }
}
