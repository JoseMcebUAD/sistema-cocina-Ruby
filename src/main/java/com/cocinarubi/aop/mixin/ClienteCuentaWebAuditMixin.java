package com.cocinarubi.aop.mixin;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Excluye el hash de contraseña de los snapshots de auditoría para que no quede
 * expuesto en datos_antes / datos_despues de la tabla auditoria.
 */
public abstract class ClienteCuentaWebAuditMixin {
    @JsonIgnore abstract String getPasswordHash();
}
