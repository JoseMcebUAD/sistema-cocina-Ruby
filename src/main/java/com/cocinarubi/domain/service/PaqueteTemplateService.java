package com.cocinarubi.domain.service;

import com.cocinarubi.DBConstants.DiaSemana;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.CategoriaProducto;
import com.cocinarubi.dao.ComidaRepository;
import com.cocinarubi.dao.ComplementoRepository;
import com.cocinarubi.dao.DesayunoRepository;
import com.cocinarubi.dao.PaqueteTemplateRepository;
import com.cocinarubi.dao.ProductoCocinaRepository;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.Complemento;
import com.cocinarubi.domain.entity.Desayuno;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import com.cocinarubi.domain.entity.PaqueteTemplateComida;
import com.cocinarubi.domain.entity.ProductoCocina;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.PaqueteTemplateLineaRequestDTO;
import com.cocinarubi.presentation.dto.request.PaqueteTemplateRequestDTO;
import com.cocinarubi.presentation.dto.response.PaqueteTemplateLineaResponseDTO;
import com.cocinarubi.presentation.dto.response.PaqueteTemplateResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Servicio de dominio del template de Paquete (subscripción semanal).
 * Valida integridad polimórfica de las líneas contra las tablas maestras
 * (misma estrategia que {@link ComboService}) y normaliza la lista CSV de
 * días habilitados contra el enum {@link DiaSemana}.
 *
 * <p>Capa: Service — lógica de negocio del template de paquete-subscripción.</p>
 */
@Service
public class PaqueteTemplateService {

    private final PaqueteTemplateRepository paqueteTemplateRepository;
    private final ComidaRepository comidaRepository;
    private final DesayunoRepository desayunoRepository;
    private final ComplementoRepository complementoRepository;
    private final ProductoCocinaRepository productoCocinaRepository;

    public PaqueteTemplateService(PaqueteTemplateRepository paqueteTemplateRepository,
                                  ComidaRepository comidaRepository,
                                  DesayunoRepository desayunoRepository,
                                  ComplementoRepository complementoRepository,
                                  ProductoCocinaRepository productoCocinaRepository) {
        this.paqueteTemplateRepository = paqueteTemplateRepository;
        this.comidaRepository = comidaRepository;
        this.desayunoRepository = desayunoRepository;
        this.complementoRepository = complementoRepository;
        this.productoCocinaRepository = productoCocinaRepository;
    }

    @Transactional(readOnly = true)
    public List<PaqueteTemplateResponseDTO> findAll() {
        List<PaqueteTemplate> list = paqueteTemplateRepository.findAllWithComidas();
        Map<CategoriaProducto, Map<Integer, String>> nombres = resolverNombres(list);
        return list.stream().map(pt -> toResponse(pt, nombres)).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<PaqueteTemplateResponseDTO> findAllPaginado(Pageable pageable) {
        Page<PaqueteTemplate> pagina = paqueteTemplateRepository.findAllWithComidasPaginado(pageable);
        Map<CategoriaProducto, Map<Integer, String>> nombres = resolverNombres(pagina.getContent());
        return pagina.map(pt -> toResponse(pt, nombres));
    }

    @Transactional(readOnly = true)
    public List<PaqueteTemplateResponseDTO> findDisponibles() {
        List<PaqueteTemplate> list = paqueteTemplateRepository.findByEstatusWithComidas(Estatus.DISPONIBLE);
        Map<CategoriaProducto, Map<Integer, String>> nombres = resolverNombres(list);
        return list.stream().map(pt -> toResponse(pt, nombres)).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PaqueteTemplateResponseDTO findById(int id) {
        PaqueteTemplate pt = paqueteTemplateRepository.findByIdWithComidas(id)
                .orElseThrow(() -> new BusinessException(
                        "Paquete no encontrado con id: " + id, HttpStatus.NOT_FOUND));
        return toResponse(pt, resolverNombres(List.of(pt)));
    }

    @Transactional
    public PaqueteTemplateResponseDTO save(PaqueteTemplateRequestDTO dto) {
        String diasNormalizados = normalizarDias(dto.getDiasHabilitados());
        validarLineas(dto.getComidas());

        PaqueteTemplate pt = PaqueteTemplate.builder()
                .nombre(dto.getNombre())
                .descripcion(dto.getDescripcion())
                .precio(dto.getPrecio())
                .duracionSemanas(dto.getDuracionSemanas())
                .diasHabilitados(diasNormalizados)
                .comidasPorDia(dto.getComidasPorDia())
                .fechaInicioOpcional(dto.getFechaInicioOpcional())
                .estatus(dto.getEstatus())
                .comidas(new ArrayList<>())
                .build();

        dto.getComidas().forEach(l -> pt.addComida(PaqueteTemplateComida.builder()
                .tipoProducto(l.getTipoProducto())
                .idProducto(l.getIdProducto())
                .cantidad(l.getCantidad())
                .build()));

        PaqueteTemplate persistido = paqueteTemplateRepository.save(pt);
        return toResponse(persistido, resolverNombres(List.of(persistido)));
    }

    @Transactional
    public PaqueteTemplateResponseDTO update(int id, PaqueteTemplateRequestDTO dto) {
        String diasNormalizados = normalizarDias(dto.getDiasHabilitados());
        validarLineas(dto.getComidas());

        PaqueteTemplate existente = paqueteTemplateRepository.findByIdWithComidas(id)
                .orElseThrow(() -> new BusinessException(
                        "Paquete no encontrado con id: " + id, HttpStatus.NOT_FOUND));
        existente.setNombre(dto.getNombre());
        existente.setDescripcion(dto.getDescripcion());
        existente.setPrecio(dto.getPrecio());
        existente.setDuracionSemanas(dto.getDuracionSemanas());
        existente.setDiasHabilitados(diasNormalizados);
        existente.setComidasPorDia(dto.getComidasPorDia());
        existente.setFechaInicioOpcional(dto.getFechaInicioOpcional());
        existente.setEstatus(dto.getEstatus());
        existente.getComidas().clear();
        paqueteTemplateRepository.saveAndFlush(existente); // DELETE huérfanos antes del INSERT

        dto.getComidas().forEach(l -> existente.addComida(PaqueteTemplateComida.builder()
                .tipoProducto(l.getTipoProducto())
                .idProducto(l.getIdProducto())
                .cantidad(l.getCantidad())
                .build()));

        PaqueteTemplate actualizado = paqueteTemplateRepository.save(existente);
        return toResponse(actualizado, resolverNombres(List.of(actualizado)));
    }

    @Transactional
    public void delete(int id) {
        if (!paqueteTemplateRepository.existsById(id)) {
            throw new BusinessException(
                    "Paquete no encontrado con id: " + id, HttpStatus.NOT_FOUND);
        }
        paqueteTemplateRepository.deleteById(id);
    }

    /** Utilidad interna reusable por el futuro servicio de compra de subscripción (HU02). */
    public PaqueteTemplate findEntityById(int id) {
        return paqueteTemplateRepository.findByIdWithComidas(id)
                .orElseThrow(() -> new BusinessException(
                        "Paquete no encontrado con id: " + id, HttpStatus.NOT_FOUND));
    }

    /**
     * Resuelve nombres de productos para una lista de templates (máx 4 queries,
     * una por tipo). Usado por {@code SuscripcionSemanalService} para poblar el
     * snapshot inmutable de {@code suscripcion_semanal_comida} al momento de
     * comprar (HU02).
     */
    public Map<CategoriaProducto, Map<Integer, String>> resolverNombresPara(List<PaqueteTemplate> templates) {
        return resolverNombres(templates);
    }

    // ── Validaciones ───────────────────────────────────────────────────────────

    /**
     * Parsea el CSV de días, verifica que cada token exista en {@link DiaSemana},
     * descarta duplicados y devuelve la lista normalizada en el orden del enum.
     */
    private String normalizarDias(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new BusinessException(
                    "Debe indicar al menos un día habilitado",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
        Set<DiaSemana> dias = new LinkedHashSet<>();
        for (String token : csv.split(",")) {
            String t = token.trim().toUpperCase();
            if (t.isEmpty()) continue;
            try {
                dias.add(DiaSemana.valueOf(t));
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(
                        "Día habilitado no válido: '" + token + "'. Valores permitidos: " +
                                Arrays.toString(DiaSemana.values()),
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
        if (dias.isEmpty()) {
            throw new BusinessException(
                    "Debe indicar al menos un día habilitado",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
        // Reordena siguiendo el orden natural del enum (LUN..DOM).
        return Arrays.stream(DiaSemana.values())
                .filter(dias::contains)
                .map(Enum::name)
                .collect(Collectors.joining(","));
    }

    private void validarLineas(List<PaqueteTemplateLineaRequestDTO> lineas) {
        Map<CategoriaProducto, Set<Integer>> idsPorTipo = new EnumMap<>(CategoriaProducto.class);
        for (PaqueteTemplateLineaRequestDTO linea : lineas) {
            idsPorTipo.computeIfAbsent(linea.getTipoProducto(), k -> new HashSet<>())
                    .add(linea.getIdProducto());
        }
        for (Map.Entry<CategoriaProducto, Set<Integer>> e : idsPorTipo.entrySet()) {
            Set<Integer> encontrados = idsExistentes(e.getKey(), e.getValue());
            Set<Integer> faltantes = new HashSet<>(e.getValue());
            faltantes.removeAll(encontrados);
            if (!faltantes.isEmpty()) {
                throw new BusinessException(
                        "No existen los siguientes " + e.getKey() + " con id: " + faltantes,
                        HttpStatus.NOT_FOUND);
            }
        }
    }

    private Set<Integer> idsExistentes(CategoriaProducto tipo, Set<Integer> ids) {
        List<Integer> lista = new ArrayList<>(ids);
        return switch (tipo) {
            case COMIDA -> comidaRepository.findAllById(lista).stream()
                    .map(Comida::getIdComida).collect(Collectors.toSet());
            case DESAYUNO -> desayunoRepository.findAllById(lista).stream()
                    .map(Desayuno::getIdDesayuno).collect(Collectors.toSet());
            case COMPLEMENTO -> complementoRepository.findAllById(lista).stream()
                    .map(Complemento::getIdComplemento).collect(Collectors.toSet());
            case PRODUCTO_COCINA -> productoCocinaRepository.findAllById(lista).stream()
                    .map(ProductoCocina::getIdProductoCocina).collect(Collectors.toSet());
        };
    }

    // ── Response mapping ───────────────────────────────────────────────────────

    /** Pre-computa nombres de productos en máximo 4 queries (una por tipo). */
    private Map<CategoriaProducto, Map<Integer, String>> resolverNombres(List<PaqueteTemplate> templates) {
        Map<CategoriaProducto, Set<Integer>> idsPorTipo = new EnumMap<>(CategoriaProducto.class);
        for (PaqueteTemplate pt : templates) {
            for (PaqueteTemplateComida c : pt.getComidas()) {
                idsPorTipo.computeIfAbsent(c.getTipoProducto(), k -> new HashSet<>())
                        .add(c.getIdProducto());
            }
        }
        Map<CategoriaProducto, Map<Integer, String>> resultado = new EnumMap<>(CategoriaProducto.class);
        for (Map.Entry<CategoriaProducto, Set<Integer>> e : idsPorTipo.entrySet()) {
            resultado.put(e.getKey(), cargarNombres(e.getKey(), e.getValue()));
        }
        return resultado;
    }

    private Map<Integer, String> cargarNombres(CategoriaProducto tipo, Set<Integer> ids) {
        List<Integer> lista = new ArrayList<>(ids);
        Map<Integer, String> mapa = new HashMap<>();
        switch (tipo) {
            case COMIDA -> comidaRepository.findAllById(lista)
                    .forEach(c -> mapa.put(c.getIdComida(), c.getNombreComida()));
            case DESAYUNO -> desayunoRepository.findAllById(lista)
                    .forEach(d -> mapa.put(d.getIdDesayuno(), d.getNombreDesayuno()));
            case COMPLEMENTO -> complementoRepository.findAllById(lista)
                    .forEach(c -> mapa.put(c.getIdComplemento(), c.getNombreComplemento()));
            case PRODUCTO_COCINA -> productoCocinaRepository.findAllById(lista)
                    .forEach(pc -> mapa.put(pc.getIdProductoCocina(), pc.getNombreProducto()));
        }
        return mapa;
    }

    private PaqueteTemplateResponseDTO toResponse(PaqueteTemplate pt,
                                                  Map<CategoriaProducto, Map<Integer, String>> nombres) {
        List<PaqueteTemplateLineaResponseDTO> lineas = pt.getComidas().stream().map(c ->
                new PaqueteTemplateLineaResponseDTO(
                        c.getIdPaqueteTemplateComida(),
                        c.getTipoProducto(),
                        c.getIdProducto(),
                        nombres.getOrDefault(c.getTipoProducto(), Map.of())
                                .getOrDefault(c.getIdProducto(), "(producto no encontrado)"),
                        c.getCantidad()
                )
        ).collect(Collectors.toList());
        return new PaqueteTemplateResponseDTO(
                pt.getIdPaqueteTemplate(),
                pt.getNombre(),
                pt.getDescripcion(),
                pt.getPrecio(),
                pt.getDuracionSemanas(),
                pt.getDiasHabilitados(),
                pt.getComidasPorDia(),
                pt.getFechaInicioOpcional(),
                pt.getEstatus(),
                lineas
        );
    }
}
