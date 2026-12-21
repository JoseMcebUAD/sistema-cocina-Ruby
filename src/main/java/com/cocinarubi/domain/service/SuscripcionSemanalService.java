package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.DiaSemana;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.cocinarubi.DBConstants.TipoLineaCombo;
import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import com.cocinarubi.domain.entity.PaqueteTemplateComida;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.entity.SuscripcionSemanalComida;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalCompraRequestDTO;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalRequestDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalComidaResponseDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Gestiona el ciclo de vida de las suscripciones semanales de comidas.
 * Capa: Service — lógica de negocio de suscripciones.
 *
 * <p>Épica Paquete:
 * <ul>
 *   <li>{@link #save} y {@link #update}: flujo legacy del admin (sin template).</li>
 *   <li>{@link #comprarPaquete}: flujo nuevo (HU02) que hace snapshot inmutable
 *       del template vigente y de sus comidas en el momento de la compra.
 *       HU03 agregará la validación "no acumulable" y HU05 el requisito de
 *       cliente registrado.</li>
 * </ul>
 *
 * <p><b>Modelo de elegibilidad (CARD-110 · HU109 CA8):</b>
 * el paquete no define un set de comidas a priori. El cupo se consume contra
 * las comidas del menú vigente del día que cumplan:
 * {@code tipoComida = FIJA} + porción media (es decir, con {@code precioMedia}
 * no nulo) + {@code estatus = DISPONIBLE}. El snapshot de
 * {@code SuscripcionSemanalComida} queda vacío cuando el template se
 * registró sin líneas (que es el caso canónico v1) y se mantiene como
 * contrato para futuras campañas que decidan restringir a un sub-set.
 * Cualquier flujo que consuma cupo debe filtrar por esos tres criterios al
 * leer el catálogo del día, nunca contra el snapshot.</p>
 */
@Service
public class SuscripcionSemanalService {

    private final SuscripcionSemanalRepository suscripcionSemanalRepository;
    private final PaqueteTemplateService paqueteTemplateService;
    private final ClienteCuentaWebRepository clienteCuentaWebRepository;

    public SuscripcionSemanalService(SuscripcionSemanalRepository suscripcionSemanalRepository,
                                     PaqueteTemplateService paqueteTemplateService,
                                     ClienteCuentaWebRepository clienteCuentaWebRepository) {
        this.suscripcionSemanalRepository = suscripcionSemanalRepository;
        this.paqueteTemplateService = paqueteTemplateService;
        this.clienteCuentaWebRepository = clienteCuentaWebRepository;
    }

    @Transactional(readOnly = true)
    public Page<SuscripcionSemanalResponseDTO> findAll(Pageable pageable) {
        return suscripcionSemanalRepository.findAll(pageable).map(this::toResponseDTO);
    }

    @Transactional(readOnly = true)
    public List<SuscripcionSemanalResponseDTO> findAll() {
        return suscripcionSemanalRepository.findAll().stream()
                .map(this::toResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public SuscripcionSemanalResponseDTO findById(int id) {
        return toResponseDTO(findEntityById(id));
    }

    /**
     * Crea una nueva suscripción semanal.
     * Si el request no incluye un código de recuperación, genera uno automáticamente
     * (8 caracteres alfanuméricos en mayúsculas derivados de un UUID).
     */
    @Transactional
    public SuscripcionSemanalResponseDTO save(SuscripcionSemanalRequestDTO dto) {
        String codigo = resolverCodigo(dto.getCodigoRecuperacion());
        if (suscripcionSemanalRepository.existsByCodigoRecuperacion(codigo)) {
            throw new BusinessException(
                    "El código de recuperación '" + codigo + "' ya existe",
                    HttpStatus.CONFLICT, ErrorCode.VALIDACION);
        }
        SuscripcionSemanal entidad = SuscripcionSemanal.builder()
                .identificadorCliente(dto.getIdentificadorCliente())
                .uuidCliente(dto.getUuidCliente())
                .semanaInicio(dto.getSemanaInicio())
                .comidasPorDia(dto.getComidasPorDia())
                .precioSuscripcion(dto.getPrecioSuscripcion())
                .metodoPago(dto.getMetodoPago())
                .codigoRecuperacion(codigo)
                .activo(dto.isActivo())
                .origen(dto.getOrigen())
                .comidas(new ArrayList<>())
                .build();
        return toResponseDTO(suscripcionSemanalRepository.save(entidad));
    }

    /**
     * Actualiza los campos editables de una suscripción existente.
     * Los campos inmutables (codigoRecuperacion, semanaInicio, origen, snapshot
     * del template si viene de HU02) no se modifican.
     */
    @Transactional
    public SuscripcionSemanalResponseDTO update(int id, SuscripcionSemanalRequestDTO dto) {
        SuscripcionSemanal existente = findEntityById(id);
        existente.setIdentificadorCliente(dto.getIdentificadorCliente());
        existente.setUuidCliente(dto.getUuidCliente());
        existente.setComidasPorDia(dto.getComidasPorDia());
        existente.setPrecioSuscripcion(dto.getPrecioSuscripcion());
        existente.setMetodoPago(dto.getMetodoPago());
        existente.setActivo(dto.isActivo());
        return toResponseDTO(suscripcionSemanalRepository.save(existente));
    }

    @Transactional
    public void delete(int id) {
        if (!suscripcionSemanalRepository.existsById(id)) {
            throw new BusinessException(
                    "Suscripción semanal no encontrada con id: " + id, HttpStatus.NOT_FOUND);
        }
        suscripcionSemanalRepository.deleteById(id);
    }

    public SuscripcionSemanal findEntityById(int id) {
        return suscripcionSemanalRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        "Suscripción semanal no encontrada con id: " + id, HttpStatus.NOT_FOUND));
    }

    /**
     * HU26: busca la subscripción activa del dispositivo autenticado por su
     * {@code uuid_cliente}. "Activa" = {@code activo=true AND fecha_expiracion >= hoy}.
     * Devuelve {@code Optional.empty()} si no hay (cliente sin subscripción).
     */
    @Transactional(readOnly = true)
    public java.util.Optional<SuscripcionSemanalResponseDTO> buscarActivaPorUuid(String uuidCliente) {
        if (uuidCliente == null || uuidCliente.isBlank()) return java.util.Optional.empty();
        java.time.LocalDate hoy = java.time.LocalDate.now(Constants.ZONA_MERIDA);
        return suscripcionSemanalRepository
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        uuidCliente, hoy)
                .map(this::toResponseDTO);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Épica Paquete · HU02 — Snapshot inmutable al comprar
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Procesa la compra de una subscripción a partir de un template vigente.
     * Hace snapshot inmutable de: precio, duración, días habilitados,
     * comidas por día y de cada comida incluida (con su nombre al momento de
     * la compra). Cualquier edición posterior del template no afecta esta
     * fila ni sus comidas (CA2 de HU02).
     *
     * <p>HU03 (no acumulable) y HU05 (solo clientes registrados) se insertarán
     * acá como validaciones adicionales antes del save.
     */
    @Transactional
    public SuscripcionSemanalResponseDTO comprarPaquete(SuscripcionSemanalCompraRequestDTO dto) {
        OrigenSuscripcion origen = dto.getOrigen() != null ? dto.getOrigen() : OrigenSuscripcion.WEB;

        // HU05: en el canal WEB solo compran clientes con cuenta registrada.
        // El controller admin (origen=COCINA) puede crear a nombre de cualquier
        // identificador manual y por eso se exime del chequeo.
        if (origen == OrigenSuscripcion.WEB) {
            Integer idCuenta = dto.getIdCuentaClienteWeb();
            if (idCuenta == null || !clienteCuentaWebRepository.existsById(idCuenta)) {
                throw new BusinessException(
                        "Debes iniciar sesión o registrarte para comprar una subscripción",
                        HttpStatus.UNAUTHORIZED, ErrorCode.CLIENTE_NO_REGISTRADO);
            }
        }

        PaqueteTemplate template = paqueteTemplateService.findEntityById(dto.getIdPaqueteTemplate());

        if (template.getEstatus() != Estatus.DISPONIBLE) {
            throw new BusinessException(
                    "El paquete '" + template.getNombre() + "' no está disponible para la compra",
                    HttpStatus.CONFLICT, ErrorCode.VALIDACION);
        }

        // HU03: bloquea compras acumulables. Se aplica siempre que haya cuenta
        // web asociada (sin importar origen) para que un admin que compra a
        // nombre de un registrado tampoco acumule.
        if (dto.getIdCuentaClienteWeb() != null) {
            LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
            suscripcionSemanalRepository
                    .findFirstByIdCuentaClienteWebAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                            dto.getIdCuentaClienteWeb(), hoy)
                    .ifPresent(activa -> {
                        throw new BusinessException(
                                "Ya tienes una subscripción activa hasta " + activa.getFechaExpiracion(),
                                HttpStatus.CONFLICT, ErrorCode.SUBSCRIPCION_YA_ACTIVA);
                    });
        }

        Set<DiaSemana> habilitados = parsearDias(template.getDiasHabilitados());
        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        LocalDate fechaBase = template.getFechaInicioOpcional() != null
                ? template.getFechaInicioOpcional()
                : hoy;
        LocalDate fechaInicio = primerDiaHabilitado(fechaBase, habilitados);
        LocalDate fechaExpiracion = ultimoDiaDelPeriodo(fechaInicio, habilitados, template.getDuracionSemanas());

        String identificador = dto.getIdentificadorCliente() != null && !dto.getIdentificadorCliente().isBlank()
                ? dto.getIdentificadorCliente().trim()
                : "Cliente web #" + (dto.getIdCuentaClienteWeb() != null ? dto.getIdCuentaClienteWeb() : "?");

        SuscripcionSemanal suscripcion = SuscripcionSemanal.builder()
                .identificadorCliente(identificador)
                .uuidCliente(dto.getUuidCliente())
                .semanaInicio(fechaInicio) // compat con flujo legacy (campo NOT NULL)
                .comidasPorDia(template.getComidasPorDia())
                .precioSuscripcion(template.getPrecio())
                .metodoPago(dto.getMetodoPago())
                .codigoRecuperacion(generarCodigoAutomatico())
                .activo(true)
                .origen(origen)
                // Snapshot del template (épica HU02):
                .idPaqueteTemplate(template.getIdPaqueteTemplate())
                .idCuentaClienteWeb(dto.getIdCuentaClienteWeb())
                .fechaInicio(fechaInicio)
                .fechaExpiracion(fechaExpiracion)
                .duracionSemanas(template.getDuracionSemanas())
                .diasHabilitados(template.getDiasHabilitados())
                .comidas(new ArrayList<>())
                .build();

        // Snapshot inmutable de las comidas: clonamos id + nombre actual + cantidad.
        Map<TipoLineaCombo, Map<Integer, String>> nombres =
                paqueteTemplateService.resolverNombresPara(Collections.singletonList(template));
        for (PaqueteTemplateComida linea : template.getComidas()) {
            String nombreAlMomento = nombres.getOrDefault(linea.getTipoProducto(), Map.of())
                    .getOrDefault(linea.getIdProducto(), "(producto no encontrado)");
            suscripcion.addComida(SuscripcionSemanalComida.builder()
                    .tipoProducto(linea.getTipoProducto())
                    .idProducto(linea.getIdProducto())
                    .nombreAlMomento(nombreAlMomento)
                    .cantidad(linea.getCantidad())
                    .build());
        }

        SuscripcionSemanal persistida = suscripcionSemanalRepository.save(suscripcion);
        return toResponseDTO(persistida);
    }

    /** Parsea CSV "LUN,MAR,MIE" a Set<DiaSemana>. Asume CSV ya normalizado por el template service. */
    private Set<DiaSemana> parsearDias(String csv) {
        Set<DiaSemana> dias = EnumSet.noneOf(DiaSemana.class);
        if (csv == null || csv.isBlank()) return dias;
        for (String token : csv.split(",")) {
            String t = token.trim().toUpperCase();
            if (t.isEmpty()) continue;
            dias.add(DiaSemana.valueOf(t));
        }
        return dias;
    }

    /** Devuelve la fechaBase si es día habilitado; si no, el siguiente día habilitado. */
    private LocalDate primerDiaHabilitado(LocalDate fechaBase, Set<DiaSemana> habilitados) {
        LocalDate dia = fechaBase;
        for (int i = 0; i < 7; i++) {
            if (habilitados.contains(DiaSemana.desde(dia.getDayOfWeek()))) return dia;
            dia = dia.plusDays(1);
        }
        return fechaBase; // never — el set no está vacío por validación del template
    }

    /**
     * Itera día a día desde fechaInicio contando los que caen en {@code habilitados}.
     * Cuando acumula {@code duracionSemanas * habilitados.size()} días, retorna ese día.
     */
    private LocalDate ultimoDiaDelPeriodo(LocalDate fechaInicio, Set<DiaSemana> habilitados, int duracionSemanas) {
        int objetivo = duracionSemanas * habilitados.size();
        int contador = 0;
        LocalDate dia = fechaInicio;
        // Cota superior: en el peor caso, duracionSemanas * 7 días calendario.
        for (int paso = 0; paso < duracionSemanas * 7 + 1; paso++) {
            if (habilitados.contains(DiaSemana.desde(dia.getDayOfWeek()))) {
                contador++;
                if (contador == objetivo) return dia;
            }
            dia = dia.plusDays(1);
        }
        return dia;
    }

    // ── Mapping ─────────────────────────────────────────────────────────────

    // Genera un código de 8 chars en mayúsculas si el caller no proporcionó uno.
    private String resolverCodigo(String codigoDelRequest) {
        if (codigoDelRequest != null && !codigoDelRequest.isBlank()) {
            return codigoDelRequest.trim().toUpperCase();
        }
        return generarCodigoAutomatico();
    }

    private String generarCodigoAutomatico() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private SuscripcionSemanalResponseDTO toResponseDTO(SuscripcionSemanal entidad) {
        SuscripcionSemanalResponseDTO dto = new SuscripcionSemanalResponseDTO(
                entidad.getIdSuscripcionSemanal(),
                entidad.getIdentificadorCliente(),
                entidad.getUuidCliente(),
                entidad.getSemanaInicio(),
                entidad.getComidasPorDia(),
                entidad.getPrecioSuscripcion(),
                entidad.getMetodoPago(),
                entidad.getCodigoRecuperacion(),
                entidad.isActivo(),
                entidad.getOrigen()
        );
        dto.setIdPaqueteTemplate(entidad.getIdPaqueteTemplate());
        dto.setIdCuentaClienteWeb(entidad.getIdCuentaClienteWeb());
        dto.setFechaInicio(entidad.getFechaInicio());
        dto.setFechaExpiracion(entidad.getFechaExpiracion());
        dto.setDuracionSemanas(entidad.getDuracionSemanas());
        dto.setDiasHabilitados(entidad.getDiasHabilitados());
        List<SuscripcionSemanalComidaResponseDTO> comidas = entidad.getComidas() == null
                ? List.of()
                : entidad.getComidas().stream().map(c -> new SuscripcionSemanalComidaResponseDTO(
                        c.getIdSuscripcionSemanalComida(),
                        c.getTipoProducto(),
                        c.getIdProducto(),
                        c.getNombreAlMomento(),
                        c.getCantidad()
                )).collect(Collectors.toList());
        dto.setComidas(comidas);
        return dto;
    }
}
