package com.cocinarubi.domain.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Transaccion registrada en MercadoPago (webhook o consulta manual al SDK).
 * Capa: Entity — audit log de pagos online vinculados a un Pedido o Suscripcion.
 *
 * <p>Idempotencia del webhook: la restriccion UNIQUE sobre {@code payment_id}
 * garantiza que una misma notificacion reenviada por MP se mapea a la misma
 * fila; la transicion de estados se maneja en {@code MercadoPagoService} con
 * un UPDATE condicional por {@code status}.</p>
 *
 * <p>El campo {@code rawNotification} guarda el JSON completo del ultimo
 * {@code Payment.find} para auditoria y debugging — no exponer en respuestas.</p>
 */
@Entity
@Table(name = "mercadopago_transaccion")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MercadoPagoTransaccion {

    /**
     * CARRITO (MP Fase 3): la transaccion no corresponde todavia a un Pedido;
     * el carrito del cliente se identifica por {@code uuid_cliente} y queda
     * embebido en {@code externalReference} con el prefijo {@code CARRITO_}.
     * Para este caso {@link #entidadId} es {@code null}.
     */
    public enum TipoEntidad { PEDIDO, SUSCRIPCION, CARRITO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_mercadopago_transaccion")
    private Long idMercadopagoTransaccion;

    @Column(name = "payment_id", length = 50, nullable = false, unique = true)
    private String paymentId;

    @Column(name = "preference_id", length = 100)
    private String preferenceId;

    @Column(name = "external_reference", length = 100)
    private String externalReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_entidad", nullable = false)
    private TipoEntidad tipoEntidad;

    /**
     * ID del Pedido/Suscripcion asociada; {@code null} cuando {@link #tipoEntidad}
     * es {@link TipoEntidad#CARRITO} porque la identidad del carrito vive en
     * {@link #externalReference} (UUID del cliente).
     */
    @Column(name = "entidad_id")
    private Long entidadId;

    @Column(name = "status", length = 30, nullable = false)
    private String status;

    @Column(name = "status_detail", length = 100)
    private String statusDetail;

    @Column(name = "monto", nullable = false, precision = 10, scale = 2)
    private BigDecimal monto;

    @Column(name = "monto_neto", precision = 10, scale = 2)
    private BigDecimal montoNeto;

    @Column(name = "monto_comision", precision = 10, scale = 2)
    private BigDecimal montoComision;

    @Column(name = "moneda", length = 3, nullable = false)
    private String moneda;

    @Column(name = "payer_email", length = 255)
    private String payerEmail;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_aprobacion")
    private LocalDateTime fechaAprobacion;

    @Column(name = "fecha_registro", nullable = false, insertable = false, updatable = false)
    private LocalDateTime fechaRegistro;

    @Lob
    @Column(name = "raw_notification", columnDefinition = "LONGTEXT")
    private String rawNotification;
}
