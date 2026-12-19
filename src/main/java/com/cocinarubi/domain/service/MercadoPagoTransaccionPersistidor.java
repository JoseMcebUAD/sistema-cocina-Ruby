package com.cocinarubi.domain.service;

import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste {@link MercadoPagoTransaccion} en su propia transaccion (REQUIRES_NEW) para
 * aislar la logica de idempotencia de la transaccion padre de
 * {@link MercadoPagoService#procesarNotificacion}.
 *
 * <p>El race condition de webhooks concurrentes se maneja con un pre-check de existencia
 * dentro del REQUIRES_NEW antes de intentar el INSERT. Atrapar {@code DataIntegrityViolationException}
 * dentro de un metodo @Transactional no funciona: Hibernate marca la sesion rollback-only
 * en el momento del flush, antes de que Spring eleve la excepcion al nivel Java, por lo que
 * el commit del REQUIRES_NEW fallaria igualmente con {@code UnexpectedRollbackException}.</p>
 *
 * <p>Este bean existe como componente separado porque Spring solo aplica REQUIRES_NEW a
 * traves del proxy AOP; una llamada self-invocation desde {@link MercadoPagoService}
 * usaria la misma sesion de Hibernate y no aislaría nada.</p>
 */
@Component
public class MercadoPagoTransaccionPersistidor {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoTransaccionPersistidor.class);

    private final MercadoPagoTransaccionRepository repository;

    public MercadoPagoTransaccionPersistidor(MercadoPagoTransaccionRepository repository) {
        this.repository = repository;
    }

    /**
     * Intenta persistir la transaccion en su propia transaccion REQUIRES_NEW.
     *
     * @return {@code true} si se guardo correctamente;
     *         {@code false} si ya existia un registro con el mismo payment_id (race condition)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean guardar(MercadoPagoTransaccion txn) {
        // Para inserts nuevos: verificar si el payment_id ya fue registrado por otro webhook
        // concurrente antes de intentar el INSERT y corromper la sesion de Hibernate.
        if (txn.getIdMercadopagoTransaccion() == null
                && repository.findByPaymentId(txn.getPaymentId()).isPresent()) {
            log.info("MercadoPago webhook: race con UNIQUE payment_id={} status={}, ignorado",
                    txn.getPaymentId(), txn.getStatus());
            return false;
        }
        repository.saveAndFlush(txn);
        return true;
    }
}
