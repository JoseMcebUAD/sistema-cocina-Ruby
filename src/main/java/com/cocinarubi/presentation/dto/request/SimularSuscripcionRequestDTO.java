package com.cocinarubi.presentation.dto.request;

import com.cocinarubi.DBConstants.CategoriaProducto;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Payload para simular qué items del carrito cubre la subscripción activa.
 * Capa: DTO — contrato del canal web para /web/suscripciones/simular.
 *
 * <p>No persiste nada: es una consulta que devuelve, por línea del carrito,
 * cuántas unidades caen dentro del cupo diario y a qué monto equivalen al
 * precio {@code precioMedia} de la comida. El frontend lo usa para pintar el
 * tachado y bajar el total mostrado en el checkout sin tocar el pedido.</p>
 *
 * <p>Las reglas de elegibilidad las aplica el service
 * ({@code SuscripcionSemanalService.simular}): hoy solo cubren comidas con
 * {@code tipoComida = FIJA}, porción {@code MEDIA} y {@code estatus = DISPONIBLE}.
 * El caller puede mandar cualquier tipo de línea; las no elegibles salen con
 * {@code cantidadCubierta = 0}.</p>
 */
public class SimularSuscripcionRequestDTO {

    @NotNull(message = "La lista de items no puede ser nula")
    @Valid
    @JsonProperty("items")
    private List<Item> items;

    public SimularSuscripcionRequestDTO() {}

    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }

    /**
     * Una línea del carrito tal como la ve el frontend. Se devuelve en la
     * respuesta mediante {@code itemId} para que el checkout mapee la
     * cobertura a la línea exacta sin recomputar nada.
     */
    public static class Item {

        /** Echo: identificador único del item en el carrito. */
        @NotNull(message = "itemId no puede ser nulo")
        @JsonProperty("itemId")
        private String itemId;

        /** Tipo de línea (hoy solo COMIDA es elegible; el resto se ignora). */
        @NotNull(message = "tipoProducto no puede ser nulo")
        @JsonProperty("tipoProducto")
        private CategoriaProducto tipoProducto;

        /** id_comida / id_desayuno / … según {@link #tipoProducto}. */
        @NotNull(message = "idProducto no puede ser nulo")
        @JsonProperty("idProducto")
        private Integer idProducto;

        /**
         * Porción elegida. Se recibe como string porque la entidad Comida no
         * la codifica en un enum y el front la envía en mayúsculas desde el
         * estado del carrito. Valores esperados: {@code "MEDIA"} o
         * {@code "ENTERA"}. Cualquier otro valor cuenta como no elegible.
         */
        @JsonProperty("tamano")
        private String tamano;

        @NotNull(message = "cantidad no puede ser nula")
        @JsonProperty("cantidad")
        private Integer cantidad;

        public Item() {}

        public String getItemId() { return itemId; }
        public void setItemId(String itemId) { this.itemId = itemId; }

        public CategoriaProducto getTipoProducto() { return tipoProducto; }
        public void setTipoProducto(CategoriaProducto tipoProducto) { this.tipoProducto = tipoProducto; }

        public Integer getIdProducto() { return idProducto; }
        public void setIdProducto(Integer idProducto) { this.idProducto = idProducto; }

        public String getTamano() { return tamano; }
        public void setTamano(String tamano) { this.tamano = tamano; }

        public Integer getCantidad() { return cantidad; }
        public void setCantidad(Integer cantidad) { this.cantidad = cantidad; }
    }
}
