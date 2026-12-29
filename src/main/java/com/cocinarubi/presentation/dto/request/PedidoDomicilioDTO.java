package com.cocinarubi.presentation.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class PedidoDomicilioDTO {

    @NotNull(message = "El id de la ruta no puede ser nulo cuando el pedido es a domicilio")
    @Positive(message = "El id de la ruta debe ser mayor a cero")
    @JsonProperty("idRuta")
    private Integer idRuta;

    /**
     * Tope alineado con el ancho de {@code pedido_domicilio.direccion}, VARCHAR(255).
     *
     * <p>MySQL corre en {@code STRICT_TRANS_TABLES}: no trunca, lanza. Sin este
     * {@code @Size} una dirección más larga hacía fallar el alta con un 500 al
     * confirmar el pedido, después de que el cliente llenara todo el formulario
     * (CARD-152). El tope de web no alcanzaba: mobile y cualquier llamada directa
     * al API provocaban el mismo 500. Si se amplía la columna, hay que mover este
     * número con ella.</p>
     */
    @NotBlank(message = "La dirección de entrega no puede estar vacía")
    @Size(max = 255, message = "La dirección de entrega no puede exceder 255 caracteres")
    @JsonProperty("direccion")
    private String direccion;

    @JsonProperty("codigo")
    private String codigo;

    @JsonProperty("latitud")
    private BigDecimal latitud;

    @JsonProperty("longitud")
    private BigDecimal longitud;

    @NotNull(message = "La tarifa no puede ser nula")
    @Positive(message = "La tarifa debe ser mayor a cero")
    @JsonProperty("tarifa")
    private BigDecimal tarifa;

    @JsonProperty("tarifasEspeciales")
    private BigDecimal tarifasEspeciales;

    public PedidoDomicilioDTO() {}

    public PedidoDomicilioDTO(Integer idRuta, String direccion, String codigo,
                               BigDecimal latitud, BigDecimal longitud,
                               BigDecimal tarifa, BigDecimal tarifasEspeciales) {
        this.idRuta = idRuta;
        this.direccion = direccion;
        this.codigo = codigo;
        this.latitud = latitud;
        this.longitud = longitud;
        this.tarifa = tarifa;
        this.tarifasEspeciales = tarifasEspeciales;
    }

    public Integer getIdRuta() { return idRuta; }
    public void setIdRuta(Integer idRuta) { this.idRuta = idRuta; }

    public String getDireccion() { return direccion; }
    public void setDireccion(String direccion) { this.direccion = direccion; }

    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }

    public BigDecimal getLatitud() { return latitud; }
    public void setLatitud(BigDecimal latitud) { this.latitud = latitud; }

    public BigDecimal getLongitud() { return longitud; }
    public void setLongitud(BigDecimal longitud) { this.longitud = longitud; }

    public BigDecimal getTarifa() { return tarifa; }
    public void setTarifa(BigDecimal tarifa) { this.tarifa = tarifa; }

    public BigDecimal getTarifasEspeciales() { return tarifasEspeciales; }
    public void setTarifasEspeciales(BigDecimal tarifasEspeciales) { this.tarifasEspeciales = tarifasEspeciales; }
}
