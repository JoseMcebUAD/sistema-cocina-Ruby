package com.cocinarubi.presentation.dto.request;

import com.cocinarubi.DBConstants.Estatus;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class PaqueteTemplateRequestDTO {

    @NotBlank(message = "El nombre no puede estar vacío")
    @Size(max = 100, message = "El nombre no puede exceder 100 caracteres")
    @JsonProperty("nombre")
    private String nombre;

    @Size(max = 400, message = "La descripción no puede exceder 400 caracteres")
    @JsonProperty("descripcion")
    private String descripcion;

    @NotNull(message = "El precio no puede ser nulo")
    @DecimalMin(value = "0.01", message = "El precio debe ser mayor a cero")
    @JsonProperty("precio")
    private BigDecimal precio;

    @NotNull(message = "La duración en semanas no puede ser nula")
    @Min(value = 1, message = "La duración debe ser al menos 1 semana")
    @Max(value = 52, message = "La duración no puede exceder 52 semanas")
    @JsonProperty("duracionSemanas")
    private Integer duracionSemanas;

    /**
     * CSV de días habilitados (ej. "LUN,MAR,MIE,JUE,VIE"). Validación semántica
     * en el service: al menos un día, todos tienen que pertenecer a
     * {@link com.cocinarubi.DBConstants.DiaSemana}.
     */
    @NotBlank(message = "Debe indicar al menos un día habilitado")
    @Size(max = 50, message = "La lista de días habilitados no puede exceder 50 caracteres")
    @JsonProperty("diasHabilitados")
    private String diasHabilitados;

    @NotNull(message = "Las comidas por día no pueden ser nulas")
    @Min(value = 1, message = "Debe contratar al menos 1 comida por día")
    @Max(value = 10, message = "No se pueden contratar más de 10 comidas por día")
    @JsonProperty("comidasPorDia")
    private Integer comidasPorDia;

    @JsonProperty("fechaInicioOpcional")
    private LocalDate fechaInicioOpcional;

    @NotNull(message = "El estatus no puede ser nulo")
    @JsonProperty("estatus")
    private Estatus estatus;

    /**
     * Lista opcional. El paquete NO fija comidas específicas: el cupo de la
     * suscripción (`comidasPorDia × duracionSemanas`) se consume sobre las
     * comidas con {@code tipoComida = FIJA}, porción media y estatus
     * {@code DISPONIBLE} del menú vigente del día. El campo se conserva por
     * compatibilidad con el snapshot existente y por si una campaña puntual
     * decide restringir a un set — queda vacío por defecto.
     */
    @Valid
    @JsonProperty("comidas")
    private List<PaqueteTemplateLineaRequestDTO> comidas = new ArrayList<>();

    public PaqueteTemplateRequestDTO() {}

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio = precio; }

    public Integer getDuracionSemanas() { return duracionSemanas; }
    public void setDuracionSemanas(Integer duracionSemanas) { this.duracionSemanas = duracionSemanas; }

    public String getDiasHabilitados() { return diasHabilitados; }
    public void setDiasHabilitados(String diasHabilitados) { this.diasHabilitados = diasHabilitados; }

    public Integer getComidasPorDia() { return comidasPorDia; }
    public void setComidasPorDia(Integer comidasPorDia) { this.comidasPorDia = comidasPorDia; }

    public LocalDate getFechaInicioOpcional() { return fechaInicioOpcional; }
    public void setFechaInicioOpcional(LocalDate fechaInicioOpcional) { this.fechaInicioOpcional = fechaInicioOpcional; }

    public Estatus getEstatus() { return estatus; }
    public void setEstatus(Estatus estatus) { this.estatus = estatus; }

    public List<PaqueteTemplateLineaRequestDTO> getComidas() { return comidas; }
    public void setComidas(List<PaqueteTemplateLineaRequestDTO> comidas) {
        this.comidas = comidas != null ? comidas : new ArrayList<>();
    }
}
