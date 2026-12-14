package com.cocinarubi.dao;

import com.cocinarubi.domain.entity.FondoCaja;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface FondoCajaRepository extends JpaRepository<FondoCaja, Integer> {

    Optional<FondoCaja> findByFecha(LocalDate fecha);

    Optional<FondoCaja> findFirstByFechaLessThanOrderByFechaDesc(LocalDate fecha);
}
