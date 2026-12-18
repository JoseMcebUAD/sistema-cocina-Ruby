package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion.TipoEntidad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MercadoPagoTransaccionRepository
        extends JpaRepository<MercadoPagoTransaccion, Long> {

    Optional<MercadoPagoTransaccion> findByPaymentId(String paymentId);

    Optional<MercadoPagoTransaccion> findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
            TipoEntidad tipoEntidad, Long entidadId);
}
