package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.SuscripcionSemanal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio JPA para {@link SuscripcionSemanal}.
 * Capa: Repository — acceso a datos.
 */
public interface SuscripcionSemanalRepository extends JpaRepository<SuscripcionSemanal, Integer> {

    Page<SuscripcionSemanal> findByActivoOrderBySemanaInicioDesc(boolean activo, Pageable pageable);

    List<SuscripcionSemanal> findBySemanaInicio(LocalDate semanaInicio);

    boolean existsByCodigoRecuperacion(String codigoRecuperacion);

    Optional<SuscripcionSemanal> findByUuidCliente(String uuidCliente);

    /**
     * CARD-147: la subscripción vigente del cliente <b>para un paquete concreto</b>,
     * esté activa o pendiente de que la cocina confirme el pago.
     *
     * <p>A diferencia de las dos de arriba, esta <b>no</b> filtra por
     * {@code activo}: desde CARD-146 la compra nace inactiva, y una compra
     * pendiente tiene que bloquear igual que una activa — si no, el cliente
     * puede comprar el mismo paquete varias veces mientras la cocina todavía
     * no vio la primera. Quién bloquea y quién no lo decide el servicio, que
     * es el que conoce la ventana de renovación.
     *
     * <p>Filtra por template y no por cliente a secas porque la regla es por
     * paquete: tener el semanal no impide comprar uno distinto.
     */
    Optional<SuscripcionSemanal> findFirstByIdCuentaClienteWebAndIdPaqueteTemplateAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
            Integer idCuentaClienteWeb, Integer idPaqueteTemplate, LocalDate hoy);

    /**
     * HU26: devuelve la subscripción activa del dispositivo autenticado (si
     * existe). Usa el {@code uuid_cliente} del {@link com.cocinarubi.domain.entity.Cliente}
     * expuesto por {@code ClienteSessionFilter}, evitando que el frontend tenga
     * que mandar el {@code idCuentaClienteWeb} (anti-IDOR en el GET).
     */
    Optional<SuscripcionSemanal> findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
            String uuidCliente, LocalDate hoy);
}
