package com.cocinarubi.dao;

import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio JPA para {@link PaqueteTemplate}.
 * Capa: Repository — acceso a datos.
 */
public interface PaqueteTemplateRepository extends JpaRepository<PaqueteTemplate, Integer> {

    // JOIN FETCH para evitar N+1 cuando se expone el detalle del template.
    @Query("SELECT DISTINCT pt FROM PaqueteTemplate pt LEFT JOIN FETCH pt.comidas")
    List<PaqueteTemplate> findAllWithComidas();

    @Query(value = "SELECT DISTINCT pt FROM PaqueteTemplate pt LEFT JOIN FETCH pt.comidas",
            countQuery = "SELECT COUNT(pt) FROM PaqueteTemplate pt")
    Page<PaqueteTemplate> findAllWithComidasPaginado(Pageable pageable);

    @Query("SELECT DISTINCT pt FROM PaqueteTemplate pt LEFT JOIN FETCH pt.comidas WHERE pt.idPaqueteTemplate = :id")
    Optional<PaqueteTemplate> findByIdWithComidas(Integer id);

    @Query("SELECT DISTINCT pt FROM PaqueteTemplate pt LEFT JOIN FETCH pt.comidas WHERE pt.estatus = :estatus")
    List<PaqueteTemplate> findByEstatusWithComidas(Estatus estatus);
}
