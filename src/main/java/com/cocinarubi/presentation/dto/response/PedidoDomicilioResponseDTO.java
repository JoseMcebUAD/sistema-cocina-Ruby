package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;

public class PedidoDomicilioResponseDTO {

    private int idRuta;
    private String nombreRuta;
    private String direccion;
    private String codigo;
    private BigDecimal tarifa;

    /**
     * Minutos estimados de reparto de la ruta del pedido, tomados de su OrdenRuta.
     *
     * <p>Viaja en el pedido —y no solo en /web/rutas— para que la confirmacion y el historial
     * muestren el tiempo que se le prometio al cliente, aunque despues le cambien el horario a
     * la zona. Null si el pedido no es a domicilio, si la ruta se borro del catalogo o si su
     * grupo no tiene tiempo cargado.
     */
    private Integer tiempoEstimadoMin;

    public PedidoDomicilioResponseDTO() {}

    public PedidoDomicilioResponseDTO(int idRuta, String nombreRuta, String direccion, String codigo) {
        this.idRuta = idRuta;
        this.nombreRuta = nombreRuta;
        this.direccion = direccion;
        this.codigo = codigo;
    }

    public int getIdRuta() { return idRuta; }
    public void setIdRuta(int idRuta) { this.idRuta = idRuta; }

    public String getNombreRuta() { return nombreRuta; }
    public void setNombreRuta(String nombreRuta) { this.nombreRuta = nombreRuta; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }

    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }

    public BigDecimal getTarifa() { return tarifa; }
    public void setTarifa(BigDecimal tarifa) { this.tarifa = tarifa; }

    public Integer getTiempoEstimadoMin() { return tiempoEstimadoMin; }
    public void setTiempoEstimadoMin(Integer tiempoEstimadoMin) { this.tiempoEstimadoMin = tiempoEstimadoMin; }
}
