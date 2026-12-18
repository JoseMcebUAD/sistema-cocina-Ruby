package com.cocinarubi.exception;

public enum ErrorCode {
    SIN_INVENTARIO,
    VALIDACION,
    GENERICO,
    CONFIRMATION,
    ADVERTENCIA_ELIMINACION,
    SESION_JEFA_ACTIVA,
    /** Compra de subscripción desde canal WEB sin cuenta registrada (HU05). */
    CLIENTE_NO_REGISTRADO,
    /** Compra de subscripción mientras ya existe una activa para el cliente (HU03). */
    SUBSCRIPCION_YA_ACTIVA,
    /** Intento de crear pedido web mientras el modo alta demanda está activo (HU31). */
    ALTA_DEMANDA
}
