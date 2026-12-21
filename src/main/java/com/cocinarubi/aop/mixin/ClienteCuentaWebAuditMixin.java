package com.cocinarubi.aop.mixin;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Excluye el hash de contraseña de los snapshots de auditoría para que no quede
 * expuesto en datos_antes / datos_despues de la tabla auditoria.
 *
 * El carrito tampoco se audita: es un blob JSON que puede pesar varios KB y que
 * cambia en cada compra, así que duplicarlo en cada fila de auditoría infla la
 * tabla sin aportar nada revisable. Teléfono y dirección sí se auditan: ahí el
 * historial de cambios es información útil.
 */
public abstract class ClienteCuentaWebAuditMixin {
    @JsonIgnore abstract String getPasswordHash();

    @JsonIgnore abstract String getCarritoActivo();
}
