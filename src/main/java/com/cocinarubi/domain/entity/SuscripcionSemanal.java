package com.cocinarubi.domain.entity;

import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Representa una suscripción semanal de comidas contratada por un cliente.
 *
 * <p>El cliente paga una tarifa fija y tiene derecho a un número determinado de
 * comidas gratis por día habilitado durante el período activo. El campo
 * {@code codigoRecuperacion} permite recuperar la suscripción al cambiar de
 * dispositivo o activarla manualmente.</p>
 *
 * <p><b>Snapshot inmutable (épica Paquete · HU02):</b> al comprarse un paquete
 * desde el template se copian aquí {@code duracionSemanas}, {@code diasHabilitados},
 * fechas y las comidas incluidas (ver {@link SuscripcionSemanalComida}). Los
 * campos legacy (pre-épica) quedan en NULL — HU02 / HU05 son quienes los pueblan.</p>
 *
 * <p>Capa: Entity — persistencia.</p>
 */
@Entity
@Table(name = "suscripcion_semanal")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SuscripcionSemanal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_suscripcion_semanal")
    private Integer idSuscripcionSemanal;

    @Column(name = "identificador_cliente", nullable = false, length = 150)
    private String identificadorCliente;

    @Column(name = "uuid_cliente", length = 45)
    private String uuidCliente;

    @Column(name = "semana_inicio", nullable = false)
    private LocalDate semanaInicio;

    @Column(name = "comidas_por_dia", nullable = false)
    private int comidasPorDia;

    @Column(name = "precio_suscripcion", nullable = false)
    private BigDecimal precioSuscripcion;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_pago", nullable = false, length = 20)
    private MetodoPago metodoPago;

    @Column(name = "codigo_recuperacion", nullable = false, unique = true, length = 30)
    private String codigoRecuperacion;

    /**
     * Se conserva junto a {@link #estado} porque lo leen 26 puntos del código.
     * Los dos tienen que contar lo mismo: {@code activo == (estado == ACTIVA)}.
     * Para mantenerlos en sintonía sin depender de que cada llamador se acuerde,
     * usar {@link #marcarActiva()} y {@link #marcarPendienteDePago()} en lugar de
     * tocar cualquiera de los dos a mano.
     */
    @Column(name = "activo", nullable = false)
    private boolean activo;

    /**
     * Distingue «comprada, esperando que la cocina confirme el pago» de
     * «habilitada» (CARD-149). El cobro se acuerda fuera del sistema.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 15)
    private EstadoSuscripcion estado;

    @Enumerated(EnumType.STRING)
    @Column(name = "origen", nullable = false, length = 10)
    private OrigenSuscripcion origen;

    // ── Épica Paquete (nullable hasta HU02/HU05 que las pueblan al comprar) ──

    @Column(name = "id_paquete_template")
    private Integer idPaqueteTemplate;

    @Column(name = "id_cuenta_cliente_web")
    private Integer idCuentaClienteWeb;

    @Column(name = "fecha_inicio")
    private LocalDate fechaInicio;

    @Column(name = "fecha_expiracion")
    private LocalDate fechaExpiracion;

    @Column(name = "duracion_semanas")
    private Integer duracionSemanas;

    @Column(name = "dias_habilitados", length = 50)
    private String diasHabilitados;

    @OneToMany(mappedBy = "suscripcionSemanal",
               cascade = CascadeType.ALL,
               orphanRemoval = true,
               fetch = FetchType.LAZY)
    @Builder.Default
    private List<SuscripcionSemanalComida> comidas = new ArrayList<>();

    public void addComida(SuscripcionSemanalComida item) {
        item.setSuscripcionSemanal(this);
        this.comidas.add(item);
    }

    // ── Estado (CARD-149) ────────────────────────────────────────────────────

    /** La cocina confirmó el pago: habilita la suscripción. */
    public void marcarActiva() {
        this.estado = EstadoSuscripcion.ACTIVA;
        this.activo = true;
    }

    /**
     * Vuelve a dejarla a la espera de que la cocina confirme el pago.
     *
     * <p>Es también lo que ocurre al apagar una activa: con dos estados no existe
     * «cancelada», así que apagarla la devuelve a pendiente.
     */
    public void marcarPendienteDePago() {
        this.estado = EstadoSuscripcion.PENDIENTE_PAGO;
        this.activo = false;
    }

    /** Aplica el estado que corresponde al flag, para los flujos que aún razonan con el booleano. */
    public void sincronizarEstadoDesdeActivo(boolean activo) {
        if (activo) {
            marcarActiva();
        } else {
            marcarPendienteDePago();
        }
    }
}
