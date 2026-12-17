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
     * HU03: devuelve la subscripción activa del cliente web (si existe) para
     * bloquear compras acumulables. Se considera "activa" cuando el flag
     * {@code activo=true} y {@code fecha_expiracion >= hoy}.
     */
    Optional<SuscripcionSemanal> findFirstByIdCuentaClienteWebAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
            Integer idCuentaClienteWeb, LocalDate hoy);

    /**
     * HU26: devuelve la subscripción activa del dispositivo autenticado (si
     * existe). Usa el {@code uuid_cliente} del {@link com.cocinarubi.domain.entity.Cliente}
     * expuesto por {@code ClienteSessionFilter}, evitando que el frontend tenga
     * que mandar el {@code idCuentaClienteWeb} (anti-IDOR en el GET).
     */
    Optional<SuscripcionSemanal> findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
            String uuidCliente, LocalDate hoy);
}
