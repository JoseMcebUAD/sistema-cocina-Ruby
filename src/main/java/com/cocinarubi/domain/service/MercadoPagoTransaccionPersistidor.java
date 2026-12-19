package com.cocinarubi.domain.service;

import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste {@link MercadoPagoTransaccion} en su propia transaccion (REQUIRES_NEW) para
 * aislar la {@link DataIntegrityViolationException} del UNIQUE en {@code payment_id} de la
 * transaccion padre de {@link MercadoPagoService#procesarNotificacion}.
 *
 * <p>Cuando dos webhooks concurrentes llegan con el mismo payment_id, el segundo falla con
 * la constraint y Hibernate marca su sesion como rollback-only. Con REQUIRES_NEW ese rollback
 * afecta solo a la transaccion interna; la externa puede terminar normalmente y responder 200
 * idempotente, evitando el {@code UnexpectedRollbackException}.</p>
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
        try {
            // saveAndFlush fuerza el INSERT/UPDATE dentro del try-catch.
            // Con save() el flush ocurre al commit (fuera del try) y la
            // DataIntegrityViolationException no se atrapa, dejando la
            // transaccion REQUIRES_NEW rollback-only y propagando
            // UnexpectedRollbackException al metodo padre.
            repository.saveAndFlush(txn);
            return true;
        } catch (DataIntegrityViolationException e) {
            log.info("MercadoPago webhook: race con UNIQUE payment_id={} status={}, ignorado",
                    txn.getPaymentId(), txn.getStatus());
            return false;
        }
    }
}
