package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.DBConstants.Estatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class PaqueteTemplateResponseDTO {

    private int idPaqueteTemplate;
    private String nombre;
    private String descripcion;
    private BigDecimal precio;
    private int duracionSemanas;
    private String diasHabilitados;
    private int comidasPorDia;
    private LocalDate fechaInicioOpcional;
    private Estatus estatus;
    private List<PaqueteTemplateLineaResponseDTO> comidas;

    public PaqueteTemplateResponseDTO() {}

    public PaqueteTemplateResponseDTO(int idPaqueteTemplate, String nombre, String descripcion,
                                      BigDecimal precio, int duracionSemanas, String diasHabilitados,
                                      int comidasPorDia, LocalDate fechaInicioOpcional, Estatus estatus,
                                      List<PaqueteTemplateLineaResponseDTO> comidas) {
        this.idPaqueteTemplate = idPaqueteTemplate;
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.precio = precio;
        this.duracionSemanas = duracionSemanas;
        this.diasHabilitados = diasHabilitados;
        this.comidasPorDia = comidasPorDia;
        this.fechaInicioOpcional = fechaInicioOpcional;
        this.estatus = estatus;
        this.comidas = comidas;
    }

    public int getIdPaqueteTemplate() { return idPaqueteTemplate; }
    public void setIdPaqueteTemplate(int idPaqueteTemplate) { this.idPaqueteTemplate = idPaqueteTemplate; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio = precio; }

    public int getDuracionSemanas() { return duracionSemanas; }
    public void setDuracionSemanas(int duracionSemanas) { this.duracionSemanas = duracionSemanas; }

    public String getDiasHabilitados() { return diasHabilitados; }
    public void setDiasHabilitados(String diasHabilitados) { this.diasHabilitados = diasHabilitados; }

    public int getComidasPorDia() { return comidasPorDia; }
    public void setComidasPorDia(int comidasPorDia) { this.comidasPorDia = comidasPorDia; }

    public LocalDate getFechaInicioOpcional() { return fechaInicioOpcional; }
    public void setFechaInicioOpcional(LocalDate fechaInicioOpcional) { this.fechaInicioOpcional = fechaInicioOpcional; }

    public Estatus getEstatus() { return estatus; }
    public void setEstatus(Estatus estatus) { this.estatus = estatus; }

    public List<PaqueteTemplateLineaResponseDTO> getComidas() { return comidas; }
    public void setComidas(List<PaqueteTemplateLineaResponseDTO> comidas) { this.comidas = comidas; }
}
