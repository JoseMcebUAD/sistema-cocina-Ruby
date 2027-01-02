package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Visitante anónimo del menú web de Cocina rubi.
 *
 * <p>No requiere registro formal. El cliente se identifica mediante un
 * {@code uuid_cliente} generado en {@code localStorage} del navegador y
 * un {@code session_token} único. Los campos de ubicación, dirección y nombre
 * son caché de UX para mejorar la experiencia: <strong>no son la fuente de
 * verdad de entrega</strong>. La dirección real siempre se almacena en
 * {@link PedidoDomicilio}.</p>
 *
 * <p>El campo {@code id_ruta} es un caché de la última ruta detectada via cookie.
 * No debe usarse para calcular el costo de envío de un pedido; para eso se usa
 * {@link PedidoDomicilio#idRuta}.</p>
 *
 * <p>Relaciones: {@code @ManyToOne} LAZY a {@link Ruta} (nullable).</p>
 */
@Entity
@Table(name = "cliente")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Cliente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_cliente")
    private Integer idCliente;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_ruta")
    private Ruta ruta;

    @Column(name = "uuid_cliente", nullable = false, length = 45)
    private String uuidCliente;

    /** Hash SHA-256 (hex, 64 chars) del token de sesion; el token plano nunca se persiste. */
    @Column(name = "session_token_hash", nullable = false, unique = true, length = 64)
    private String sessionTokenHash;

    @Column(name = "codigo_cliente", length = 255)
    private String codigoCliente;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "ubicacion_latitud", precision = 10, scale = 7)
    private BigDecimal ubicacionLatitud;

    @Column(name = "ubicacion_longitud", precision = 10, scale = 7)
    private BigDecimal ubicacionLongitud;

    @Column(name = "nombre", length = 255)
    private String nombre;

    @Column(name = "direccion_cliente", length = 255)
    private String direccionCliente;

    @Column(name = "telefono", length = 16)
    private String telefono;

    @Column(name = "token_expiracion")
    private LocalDateTime tokenExpiracion;

    @Column(name = "huella")
    private String huella;

    /**
     * Cuenta web con la sesión abierta en este dispositivo; {@code null} si navega como invitado.
     *
     * <p>Es el único dato que distingue una sesión autenticada de una anónima. Antes se deducía
     * mirando si algún pedido viejo del {@code uuid_cliente} tenía {@code id_usuario_web}, pero
     * ese sello no se borra nunca: el dispositivo seguía contando como "con cuenta" después de
     * cerrar sesión. Se escribe en el registro y el login, y vuelve a {@code null} en el logout.</p>
     */
    @Column(name = "id_cuenta_cliente_web")
    private Integer idCuentaClienteWeb;

    /**
     * Snapshot JSON del carrito web antes del checkout con Mercado Pago (MP Fase 3).
     *
     * <p>En Fase 3 el Pedido no se crea antes del redirect a MP; el carrito se guarda aquí
     * y el webhook de pago aprobado lo lee para construir el Pedido. {@code null} significa
     * que no hay un checkout de MP en vuelo para este dispositivo.</p>
     *
     * <p>Se guarda en {@code cliente} y no en {@code cuenta_cliente_web} para cubrir tanto
     * invitados como usuarios registrados: ambos se identifican por {@code uuid_cliente}.
     * El backend trata el contenido como blob opaco; la validación estructural la hace el
     * webhook al deserializarlo para construir el Pedido.</p>
     */
    @Column(name = "carrito_activo", columnDefinition = "TEXT")
    private String carritoActivo;

    /**
     * ID del ultimo Pedido creado por el webhook de MP a partir del
     * {@link #carritoActivo} de este cliente (MP Fase 3, Card 136). Lo escribe
     * {@code MercadoPagoService.aplicarAprobacionCarrito} tras persistir el Pedido;
     * lo lee el endpoint {@code GET /web/checkout/estado} (Card 137) para que el
     * frontend pueda pasar al flujo de confirmacion normal.
     *
     * <p>No es FK (no debe bloquear borrados administrativos del pedido). {@code null}
     * cuando el cliente nunca pago un carrito con MP o cuando el webhook aun no proceso
     * el pago aprobado.</p>
     */
    @Column(name = "carrito_ultimo_id_pedido")
    private Long carritoUltimoIdPedido;
}
