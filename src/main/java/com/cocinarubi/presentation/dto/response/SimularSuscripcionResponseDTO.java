package com.cocinarubi.presentation.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * Respuesta de /web/suscripciones/simular.
 * Capa: DTO — contrato del canal web.
 *
 * <p>Para cada línea del carrito que llegó en el request devuelve cuántas
 * unidades caen dentro del cupo y el monto equivalente a {@code precioMedia}
 * de la comida. El checkout del web usa {@code items[*].itemId} como clave
 * para pintar el tachado y {@code montoTotalCubierto} para el total real.</p>
 *
 * <p>Las razones por las que {@code cupoDiario = 0} aunque haya subscripción
 * activa (hoy fuera del rango de vigencia o día no habilitado) no se exponen
 * aquí: el frontend ya tiene la subscripción completa vía
 * {@code GET /web/suscripciones/mi-activa} y puede derivarlas si necesita
 * explicarlo al cliente.</p>
 */
public class SimularSuscripcionResponseDTO {

    /** {@code false} cuando no hay subscripción activa (y el resto es 0/[]). */
    private boolean tieneSubscripcionActiva;

    /** Null si no hay subscripción activa. */
    private Integer idSuscripcionSemanal;

    /**
     * Unidades que todavía puede cubrir la subscripción hoy. Hoy es siempre
     * {@code comidasPorDia} del paquete (o 0 si el día no aplica). Cuando se
     * persista el consumo (TODO), aquí viajará el restante real.
     */
    private int cupoDiario;

    /** Suma de {@code items[*].montoCubierto}. Útil para el total del checkout. */
    private BigDecimal montoTotalCubierto;

    /** Un echo por cada línea del request, en el mismo orden. */
    private List<ItemCobertura> items;

    public SimularSuscripcionResponseDTO() {}

    public boolean isTieneSubscripcionActiva() { return tieneSubscripcionActiva; }
    public void setTieneSubscripcionActiva(boolean tieneSubscripcionActiva) {
        this.tieneSubscripcionActiva = tieneSubscripcionActiva;
    }

    public Integer getIdSuscripcionSemanal() { return idSuscripcionSemanal; }
    public void setIdSuscripcionSemanal(Integer idSuscripcionSemanal) {
        this.idSuscripcionSemanal = idSuscripcionSemanal;
    }

    public int getCupoDiario() { return cupoDiario; }
    public void setCupoDiario(int cupoDiario) { this.cupoDiario = cupoDiario; }

    public BigDecimal getMontoTotalCubierto() { return montoTotalCubierto; }
    public void setMontoTotalCubierto(BigDecimal montoTotalCubierto) {
        this.montoTotalCubierto = montoTotalCubierto;
    }

    public List<ItemCobertura> getItems() { return items; }
    public void setItems(List<ItemCobertura> items) { this.items = items; }

    /**
     * Cobertura de una línea: {@code 0 <= cantidadCubierta <= request.cantidad}.
     * {@code montoCubierto = comida.precioMedia * cantidadCubierta} (fuente
     * autoritativa: la entidad {@code Comida}, no el precio que mande el
     * cliente).
     */
    public static class ItemCobertura {

        private String itemId;
        private int cantidadCubierta;
        private BigDecimal montoCubierto;

        public ItemCobertura() {}

        public ItemCobertura(String itemId, int cantidadCubierta, BigDecimal montoCubierto) {
            this.itemId = itemId;
            this.cantidadCubierta = cantidadCubierta;
            this.montoCubierto = montoCubierto;
        }

        public String getItemId() { return itemId; }
        public void setItemId(String itemId) { this.itemId = itemId; }

        public int getCantidadCubierta() { return cantidadCubierta; }
        public void setCantidadCubierta(int cantidadCubierta) { this.cantidadCubierta = cantidadCubierta; }

        public BigDecimal getMontoCubierto() { return montoCubierto; }
        public void setMontoCubierto(BigDecimal montoCubierto) { this.montoCubierto = montoCubierto; }
    }
}
