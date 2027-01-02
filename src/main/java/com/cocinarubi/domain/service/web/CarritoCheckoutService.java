package com.cocinarubi.domain.service.web;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

/**
 * Deserializa el carrito web persistido en {@code cliente.carrito_activo} a un
 * {@link PedidoRequestDTO} listo para pasar a {@code PedidoService.save}
 * (MP Fase 3, Card 136). Capa: Service — adaptador entre el blob JSON opaco
 * del carrito y el flujo transaccional de creacion de pedidos.
 *
 * <p>Todo lo que no es puramente estructural (productos activos, zona valida,
 * precio correcto, etc.) lo valida {@code PedidoService.save} via sus
 * strategies. Este servicio solo se asegura de que el DTO reconstruido tiene
 * el shape minimo que esa validacion asume: {@code tipoPedido} no nulo y al
 * menos una linea de pedido no vacia.</p>
 */
@Service
public class CarritoCheckoutService {

    private final ObjectMapper objectMapper;

    public CarritoCheckoutService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Construye el DTO para crear el Pedido desde el carrito guardado del cliente.
     *
     * <p>Semantica del mapeo:
     * <ul>
     *   <li>{@code uuidCliente} siempre se sobrescribe con el parametro: nunca
     *       se confia en el valor que viene en el JSON (anti-suplantacion).</li>
     *   <li>{@code pedidoCreadoDesde = WEB} y {@code metodoPagoPrincipal = MERCADO_PAGO}
     *       se setean explicitamente: el carrito pudo persistirse con otro metodo
     *       y a esta altura el webhook de MP ya confirmo que el pago fue por MP.</li>
     *   <li>{@code saltarConfirmacion = true}: el pago ya esta aprobado, no hay
     *       ventana de prorroga que validar; el pedido entra directo al flujo normal.</li>
     * </ul>
     *
     * @throws CarritoInvalidoException si el JSON es nulo/blanco, mal formado,
     *         sin {@code tipoPedido} o sin lineas de pedido.
     */
    public PedidoRequestDTO construirDtoDesdeCarrito(String uuidCliente, String carritoJson) {
        if (carritoJson == null || carritoJson.isBlank()) {
            throw new CarritoInvalidoException("Carrito ausente para uuid=" + uuidCliente);
        }

        PedidoRequestDTO dto;
        try {
            dto = objectMapper.readValue(carritoJson, PedidoRequestDTO.class);
        } catch (JsonProcessingException e) {
            throw new CarritoInvalidoException(
                    "Carrito mal formado para uuid=" + uuidCliente + ": " + e.getOriginalMessage(), e);
        }

        if (dto.getTipoPedido() == null) {
            throw new CarritoInvalidoException(
                    "Carrito sin tipoPedido para uuid=" + uuidCliente);
        }
        boolean tieneLineas =
                (dto.getComidas() != null && !dto.getComidas().isEmpty())
                        || (dto.getDesayunos() != null && !dto.getDesayunos().isEmpty())
                        || (dto.getBasicos() != null && !dto.getBasicos().isEmpty())
                        || (dto.getProductosCocina() != null && !dto.getProductosCocina().isEmpty());
        if (!tieneLineas) {
            throw new CarritoInvalidoException(
                    "Carrito sin lineas de pedido para uuid=" + uuidCliente);
        }

        dto.setUuidCliente(uuidCliente);
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.WEB);
        dto.setMetodoPagoPrincipal(MetodoPago.MERCADO_PAGO);
        dto.setSaltarConfirmacion(true);
        return dto;
    }

    /**
     * Error interno (no una {@code BusinessException}) para que el caller
     * {@code MercadoPagoService.aplicarAprobacionCarrito} lo capture y registre
     * en {@code ErrorLog} sin que la transaccion del webhook haga rollback de la
     * {@code MercadoPagoTransaccion} ya persistida.
     */
    public static class CarritoInvalidoException extends RuntimeException {
        public CarritoInvalidoException(String message) { super(message); }
        public CarritoInvalidoException(String message, Throwable cause) { super(message, cause); }
    }
}
