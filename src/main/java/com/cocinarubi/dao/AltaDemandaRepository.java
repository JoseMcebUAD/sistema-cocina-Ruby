package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.AltaDemanda;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio del singleton de alta demanda.
 * Capa: Repository — acceso a la tabla alta_demanda (un único registro con id = 1).
 */
public interface AltaDemandaRepository extends JpaRepository<AltaDemanda, Integer> {
}
