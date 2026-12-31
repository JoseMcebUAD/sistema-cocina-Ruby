package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.OrigenSuscripcion;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class SuscripcionSemanalResponseDTO {

    private int idSuscripcionSemanal;
    private String identificadorCliente;
    private String uuidCliente;
    private LocalDate semanaInicio;
    private int comidasPorDia;
    private BigDecimal precioSuscripcion;
    private MetodoPago metodoPago;
    private String codigoRecuperacion;
    private boolean activo;

    /**
     * Distingue una compra que espera la confirmación de pago de la cocina de una
     * ya habilitada (CARD-149). Viaja junto a {@code activo}, que cuenta lo mismo
     * en booleano, para que los fronts puedan mostrar el motivo y no solo el
     * hecho de que no está activa.
     */
    private EstadoSuscripcion estado;
    private OrigenSuscripcion origen;

    // ── Épica Paquete (nullable: NULL para suscripciones legacy pre-épica) ──
    private Integer idPaqueteTemplate;
    private Integer idCuentaClienteWeb;
    private LocalDate fechaInicio;
    private LocalDate fechaExpiracion;
    private Integer duracionSemanas;
    private String diasHabilitados;
    private List<SuscripcionSemanalComidaResponseDTO> comidas;

    public SuscripcionSemanalResponseDTO() {}

    public SuscripcionSemanalResponseDTO(int idSuscripcionSemanal, String identificadorCliente,
                                         String uuidCliente, LocalDate semanaInicio,
                                         int comidasPorDia, BigDecimal precioSuscripcion,
                                         MetodoPago metodoPago, String codigoRecuperacion,
                                         boolean activo, OrigenSuscripcion origen) {
        this.idSuscripcionSemanal = idSuscripcionSemanal;
        this.identificadorCliente = identificadorCliente;
        this.uuidCliente = uuidCliente;
        this.semanaInicio = semanaInicio;
        this.comidasPorDia = comidasPorDia;
        this.precioSuscripcion = precioSuscripcion;
        this.metodoPago = metodoPago;
        this.codigoRecuperacion = codigoRecuperacion;
        this.activo = activo;
        this.origen = origen;
    }

    public int getIdSuscripcionSemanal() { return idSuscripcionSemanal; }
    public void setIdSuscripcionSemanal(int idSuscripcionSemanal) { this.idSuscripcionSemanal = idSuscripcionSemanal; }

    public String getIdentificadorCliente() { return identificadorCliente; }
    public void setIdentificadorCliente(String identificadorCliente) { this.identificadorCliente = identificadorCliente; }

    public String getUuidCliente() { return uuidCliente; }
    public void setUuidCliente(String uuidCliente) { this.uuidCliente = uuidCliente; }

    public LocalDate getSemanaInicio() { return semanaInicio; }
    public void setSemanaInicio(LocalDate semanaInicio) { this.semanaInicio = semanaInicio; }

    public int getComidasPorDia() { return comidasPorDia; }
    public void setComidasPorDia(int comidasPorDia) { this.comidasPorDia = comidasPorDia; }

    public BigDecimal getPrecioSuscripcion() { return precioSuscripcion; }
    public void setPrecioSuscripcion(BigDecimal precioSuscripcion) { this.precioSuscripcion = precioSuscripcion; }

    public MetodoPago getMetodoPago() { return metodoPago; }
    public void setMetodoPago(MetodoPago metodoPago) { this.metodoPago = metodoPago; }

    public String getCodigoRecuperacion() { return codigoRecuperacion; }
    public void setCodigoRecuperacion(String codigoRecuperacion) { this.codigoRecuperacion = codigoRecuperacion; }

    public EstadoSuscripcion getEstado() { return estado; }
    public void setEstado(EstadoSuscripcion estado) { this.estado = estado; }

    public boolean isActivo() { return activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    public OrigenSuscripcion getOrigen() { return origen; }
    public void setOrigen(OrigenSuscripcion origen) { this.origen = origen; }

    public Integer getIdPaqueteTemplate() { return idPaqueteTemplate; }
    public void setIdPaqueteTemplate(Integer idPaqueteTemplate) { this.idPaqueteTemplate = idPaqueteTemplate; }

    public Integer getIdCuentaClienteWeb() { return idCuentaClienteWeb; }
    public void setIdCuentaClienteWeb(Integer idCuentaClienteWeb) { this.idCuentaClienteWeb = idCuentaClienteWeb; }

    public LocalDate getFechaInicio() { return fechaInicio; }
    public void setFechaInicio(LocalDate fechaInicio) { this.fechaInicio = fechaInicio; }

    public LocalDate getFechaExpiracion() { return fechaExpiracion; }
    public void setFechaExpiracion(LocalDate fechaExpiracion) { this.fechaExpiracion = fechaExpiracion; }

    public Integer getDuracionSemanas() { return duracionSemanas; }
    public void setDuracionSemanas(Integer duracionSemanas) { this.duracionSemanas = duracionSemanas; }

    public String getDiasHabilitados() { return diasHabilitados; }
    public void setDiasHabilitados(String diasHabilitados) { this.diasHabilitados = diasHabilitados; }

    public List<SuscripcionSemanalComidaResponseDTO> getComidas() { return comidas; }
    public void setComidas(List<SuscripcionSemanalComidaResponseDTO> comidas) { this.comidas = comidas; }
}
