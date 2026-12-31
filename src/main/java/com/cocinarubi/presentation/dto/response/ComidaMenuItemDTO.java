package com.cocinarubi.presentation.dto.response;

import com.cocinarubi.DBConstants.TipoComida;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Vista ligera de {@link com.cocinarubi.domain.entity.Comida} para el menú web.
 * Solo expone los campos necesarios para renderizar la tarjeta de producto.
 * Capa: DTO de respuesta.
 */
public class ComidaMenuItemDTO {

    private Integer idComida;
    private String uuidComida;
    private String nombreComida;
    private String descripcion;
    private BigDecimal precioMedia;
    private BigDecimal precioEntera;
    private boolean destacado;
    private Integer limiteComplemento;
    private TipoComida tipoComida;
    private String urlImagen;
    private List<ComplementoPredeterminadoResponseDTO> complementosPredeterminados = new ArrayList<>();
    private boolean descuentoActivo;
    private String descripcionDescuento;
    private BigDecimal precioDescuento;
    // Habilita la UI de intercambio de complementos predeterminados en el menú web
    private boolean permiteSwapPredeterminados;

    public ComidaMenuItemDTO() {}

    public ComidaMenuItemDTO(Integer idComida, String uuidComida, String nombreComida, String descripcion,
                              BigDecimal precioMedia, BigDecimal precioEntera,
                              boolean destacado, Integer limiteComplemento) {
        this.idComida = idComida;
        this.uuidComida = uuidComida;
        this.nombreComida = nombreComida;
        this.descripcion = descripcion;
        this.precioMedia = precioMedia;
        this.precioEntera = precioEntera;
        this.destacado = destacado;
        this.limiteComplemento = limiteComplemento;
    }

    public Integer getIdComida() { return idComida; }
    public void setIdComida(Integer idComida) { this.idComida = idComida; }

    public String getUuidComida() { return uuidComida; }
    public void setUuidComida(String uuidComida) { this.uuidComida = uuidComida; }

    public String getNombreComida() { return nombreComida; }
    public void setNombreComida(String nombreComida) { this.nombreComida = nombreComida; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

    public BigDecimal getPrecioMedia() { return precioMedia; }
    public void setPrecioMedia(BigDecimal precioMedia) { this.precioMedia = precioMedia; }

    public BigDecimal getPrecioEntera() { return precioEntera; }
    public void setPrecioEntera(BigDecimal precioEntera) { this.precioEntera = precioEntera; }

    public boolean isDestacado() { return destacado; }
    public void setDestacado(boolean destacado) { this.destacado = destacado; }

    public Integer getLimiteComplemento() { return limiteComplemento; }
    public void setLimiteComplemento(Integer limiteComplemento) { this.limiteComplemento = limiteComplemento; }

    public TipoComida getTipoComida() { return tipoComida; }
    public void setTipoComida(TipoComida tipoComida) { this.tipoComida = tipoComida; }

    public String getUrlImagen() { return urlImagen; }
    public void setUrlImagen(String urlImagen) { this.urlImagen = urlImagen; }

    public List<ComplementoPredeterminadoResponseDTO> getComplementosPredeterminados() { return complementosPredeterminados; }
    public void setComplementosPredeterminados(List<ComplementoPredeterminadoResponseDTO> complementosPredeterminados) { this.complementosPredeterminados = complementosPredeterminados; }

    public boolean isDescuentoActivo() { return descuentoActivo; }
    public void setDescuentoActivo(boolean descuentoActivo) { this.descuentoActivo = descuentoActivo; }

    public String getDescripcionDescuento() { return descripcionDescuento; }
    public void setDescripcionDescuento(String descripcionDescuento) { this.descripcionDescuento = descripcionDescuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public boolean isPermiteSwapPredeterminados() { return permiteSwapPredeterminados; }
    public void setPermiteSwapPredeterminados(boolean permiteSwapPredeterminados) { this.permiteSwapPredeterminados = permiteSwapPredeterminados; }
}
