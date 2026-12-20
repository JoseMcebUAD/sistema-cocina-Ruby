package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;
import java.util.List;

public class BasicoPedidoResponseDTO {

    private int idBasicoPedido;
    private BasicoResponseDTO basico;
    private BigDecimal precioUnitario;
    private List<BasicoPedidoExtraResponseDTO> extras;

    /**
     * Nota del cliente para esta línea, o {@code null} si no escribió ninguna.
     * Deliberadamente fuera del constructor: añadirla ahí obligaría a tocar
     * todas las llamadas existentes, y el mapper la asigna por setter.
     */
    private String nota;

    public BasicoPedidoResponseDTO() {}

    public BasicoPedidoResponseDTO(int idBasicoPedido, BasicoResponseDTO basico,
                                    BigDecimal precioUnitario, List<BasicoPedidoExtraResponseDTO> extras) {
        this.idBasicoPedido = idBasicoPedido;
        this.basico = basico;
        this.precioUnitario = precioUnitario;
        this.extras = extras;
    }

    public int getIdBasicoPedido() { return idBasicoPedido; }
    public void setIdBasicoPedido(int idBasicoPedido) { this.idBasicoPedido = idBasicoPedido; }

    public BasicoResponseDTO getBasico() { return basico; }
    public void setBasico(BasicoResponseDTO basico) { this.basico = basico; }

    public BigDecimal getPrecioUnitario() { return precioUnitario; }
    public void setPrecioUnitario(BigDecimal precioUnitario) { this.precioUnitario = precioUnitario; }

    public List<BasicoPedidoExtraResponseDTO> getExtras() { return extras; }
    public void setExtras(List<BasicoPedidoExtraResponseDTO> extras) { this.extras = extras; }

    private boolean descuento;
    private BigDecimal precioDescuento;

    public boolean isDescuento() { return descuento; }
    public void setDescuento(boolean descuento) { this.descuento = descuento; }

    public BigDecimal getPrecioDescuento() { return precioDescuento; }
    public void setPrecioDescuento(BigDecimal precioDescuento) { this.precioDescuento = precioDescuento; }

    public String getNota() { return nota; }
    public void setNota(String nota) { this.nota = nota; }
}
