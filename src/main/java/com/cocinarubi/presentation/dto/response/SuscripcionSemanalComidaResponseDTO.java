package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.DBConstants.CategoriaProducto;

/**
 * Línea de comida snapshot-eada al momento de comprar una subscripción
 * (épica HU02 · CA1-CA3). El {@code nombreAlMomento} viene de la copia
 * inmutable y no cambia aunque luego se renombre o elimine el producto
 * original del catálogo.
 */
public class SuscripcionSemanalComidaResponseDTO {

    private int idSuscripcionSemanalComida;
    private CategoriaProducto tipoProducto;
    private int idProducto;
    private String nombreAlMomento;
    private int cantidad;

    public SuscripcionSemanalComidaResponseDTO() {}

    public SuscripcionSemanalComidaResponseDTO(int idSuscripcionSemanalComida, CategoriaProducto tipoProducto,
                                               int idProducto, String nombreAlMomento, int cantidad) {
        this.idSuscripcionSemanalComida = idSuscripcionSemanalComida;
        this.tipoProducto = tipoProducto;
        this.idProducto = idProducto;
        this.nombreAlMomento = nombreAlMomento;
        this.cantidad = cantidad;
    }

    public int getIdSuscripcionSemanalComida() { return idSuscripcionSemanalComida; }
    public void setIdSuscripcionSemanalComida(int idSuscripcionSemanalComida) { this.idSuscripcionSemanalComida = idSuscripcionSemanalComida; }

    public CategoriaProducto getTipoProducto() { return tipoProducto; }
    public void setTipoProducto(CategoriaProducto tipoProducto) { this.tipoProducto = tipoProducto; }

    public int getIdProducto() { return idProducto; }
    public void setIdProducto(int idProducto) { this.idProducto = idProducto; }

    public String getNombreAlMomento() { return nombreAlMomento; }
    public void setNombreAlMomento(String nombreAlMomento) { this.nombreAlMomento = nombreAlMomento; }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; }
}
