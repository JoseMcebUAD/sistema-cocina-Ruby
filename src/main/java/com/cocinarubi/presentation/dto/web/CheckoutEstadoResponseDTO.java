package com.cocinarubi.presentation.dto.web;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de salida para GET /web/checkout/estado (MP Fase 3, Card 137).
 * Capa: DTO response — expone el estado del checkout de carrito al frontend
 * para que decida entre seguir haciendo polling, pasar al flujo de confirmacion
 * o mostrar que la preference expiro.
 *
 * <p>Valores de {@code estado}:
 * <ul>
 *   <li>{@code "pendiente"}: carrito guardado, webhook aun no proceso el pago.</li>
 *   <li>{@code "creado"}: webhook aprobo el pago y creo el Pedido; {@code idPedido} trae el id.</li>
 *   <li>{@code "expirado"}: no hay carrito activo ni pedido asociado — el checkout nunca se completo.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckoutEstadoResponseDTO {
    private String estado;
    private Long idPedido;
}
