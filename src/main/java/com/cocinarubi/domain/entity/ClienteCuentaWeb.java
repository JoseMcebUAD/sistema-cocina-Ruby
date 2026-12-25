package com.cocinarubi.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Cuenta opcional del cliente del carrito web. Permite conservar el historial
 * de pedidos entre dispositivos y sesiones mediante un correo y contraseña.
 * Capa: Entity — representa la tabla cuenta_cliente_web.
 */
@Entity
@Table(name = "cuenta_cliente_web")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClienteCuentaWeb {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_cuenta_cliente_web")
    private Integer idCuentaClienteWeb;

    @Column(name = "correo", nullable = false, unique = true, length = 255)
    private String correo;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "nombre", length = 100)
    private String nombre;

    @Column(name = "telefono", length = 30)
    private String telefono;

    @Column(name = "direccion", length = 255)
    private String direccion;

    /**
     * Snapshot del carrito del invitado, serializado por el front como
     * {@code { items, ofertas }}. Se guarda y se devuelve sin parsear: para el
     * backend es un blob opaco (HU22 CA3/CA4). Null = no hay nada guardado.
     */
    @Column(name = "carrito_activo", columnDefinition = "TEXT")
    private String carritoActivo;

    @Column(name = "activo", nullable = false)
    private boolean activo;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    /** Hash SHA-256 del token de reset (el plano solo viaja por email). */
    @Column(name = "reset_token_hash", length = 255)
    private String resetTokenHash;

    @Column(name = "reset_token_expiracion")
    private LocalDateTime resetTokenExpiracion;
}
