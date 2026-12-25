package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.ClienteCuentaWeb;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Repositorio para cuentas del cliente web.
 * Capa: Repository — acceso a datos de cuenta_cliente_web.
 */
public interface ClienteCuentaWebRepository extends JpaRepository<ClienteCuentaWeb, Integer> {

    Optional<ClienteCuentaWeb> findByCorreo(String correo);

    boolean existsByCorreo(String correo);

    Optional<ClienteCuentaWeb> findByResetTokenHash(String resetTokenHash);
}
