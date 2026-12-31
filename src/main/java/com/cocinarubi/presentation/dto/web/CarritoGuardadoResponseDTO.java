package com.cocinarubi.presentation.dto.web;

/**
 * Respuesta mínima de PATCH /web/carrito.
 * Capa: DTO response — confirma al frontend que el carrito quedó guardado
 * sin devolver el blob JSON completo (eso lo hace GET /web/carrito).
 */
public record CarritoGuardadoResponseDTO(boolean carritoGuardado) {}
