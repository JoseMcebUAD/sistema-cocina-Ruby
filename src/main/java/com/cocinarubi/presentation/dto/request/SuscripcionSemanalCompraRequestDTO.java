package com.cocinarubi.presentation.dto.request;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Payload para comprar una subscripción a partir de un template.
 * Al procesarse, el service hace snapshot inmutable de las reglas del
 * template en la fila de {@code suscripcion_semanal} (épica HU02).
 */
public class SuscripcionSemanalCompraRequestDTO {

    @NotNull(message = "El id del paquete no puede ser nulo")
    @Positive(message = "El id del paquete debe ser mayor a cero")
    @JsonProperty("idPaqueteTemplate")
    private Integer idPaqueteTemplate;

    /** FK a cuenta_cliente_web. Requerido para origen WEB (ver HU05); null en COCINA. */
    @JsonProperty("idCuentaClienteWeb")
    private Integer idCuentaClienteWeb;

    @NotNull(message = "El método de pago no puede ser nulo")
    @JsonProperty("metodoPago")
    private MetodoPago metodoPago;

    @NotNull(message = "El origen no puede ser nulo")
    @JsonProperty("origen")
    private OrigenSuscripcion origen;

    /** Identificador legible para el operador (opcional; si falta se infiere). */
    @JsonProperty("identificadorCliente")
    private String identificadorCliente;

    @JsonProperty("uuidCliente")
    private String uuidCliente;

    public SuscripcionSemanalCompraRequestDTO() {}

    public Integer getIdPaqueteTemplate() { return idPaqueteTemplate; }
    public void setIdPaqueteTemplate(Integer idPaqueteTemplate) { this.idPaqueteTemplate = idPaqueteTemplate; }

    public Integer getIdCuentaClienteWeb() { return idCuentaClienteWeb; }
    public void setIdCuentaClienteWeb(Integer idCuentaClienteWeb) { this.idCuentaClienteWeb = idCuentaClienteWeb; }

    public MetodoPago getMetodoPago() { return metodoPago; }
    public void setMetodoPago(MetodoPago metodoPago) { this.metodoPago = metodoPago; }

    public OrigenSuscripcion getOrigen() { return origen; }
    public void setOrigen(OrigenSuscripcion origen) { this.origen = origen; }

    public String getIdentificadorCliente() { return identificadorCliente; }
    public void setIdentificadorCliente(String identificadorCliente) { this.identificadorCliente = identificadorCliente; }

    public String getUuidCliente() { return uuidCliente; }
    public void setUuidCliente(String uuidCliente) { this.uuidCliente = uuidCliente; }
}
