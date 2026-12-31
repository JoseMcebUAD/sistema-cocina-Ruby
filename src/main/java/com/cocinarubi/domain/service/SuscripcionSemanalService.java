package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.DiaSemana;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.cocinarubi.DBConstants.TipoComida;
import com.cocinarubi.DBConstants.CategoriaProducto;
import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ComidaRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import com.cocinarubi.domain.entity.PaqueteTemplateComida;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.entity.SuscripcionSemanalComida;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.SimularSuscripcionRequestDTO;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalCompraRequestDTO;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalRequestDTO;
import com.cocinarubi.presentation.dto.response.SimularSuscripcionResponseDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalComidaResponseDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    private final ComidaRepository comidaRepository;
    /**
     * Solo para leer el cupo ya gastado. La dependencia va en este sentido —y no al
     * reves— porque PedidoSuscripcionService no conoce services, unicamente repos:
     * asi la simulacion y el cobro comparten la formula del cupo sin ciclo entre beans.
     */
    private final PedidoSuscripcionService pedidoSuscripcion;

    public SuscripcionSemanalService(SuscripcionSemanalRepository suscripcionSemanalRepository,
                                     PaqueteTemplateService paqueteTemplateService,
                                     ClienteCuentaWebRepository clienteCuentaWebRepository,
                                     ComidaRepository comidaRepository,
                                     PedidoSuscripcionService pedidoSuscripcion) {
        this.suscripcionSemanalRepository = suscripcionSemanalRepository;
        this.paqueteTemplateService = paqueteTemplateService;
        this.clienteCuentaWebRepository = clienteCuentaWebRepository;
        this.comidaRepository = comidaRepository;
        this.pedidoSuscripcion = pedidoSuscripcion;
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
                .estado(dto.isActivo()
                        ? EstadoSuscripcion.ACTIVA
                        : EstadoSuscripcion.PENDIENTE_PAGO)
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
        // Aca es donde la cocina habilita la suscripcion al recibir el pago. Se usa
        // el helper y no setActivo para que el flag y el estado no se separen: son
        // dos columnas que cuentan lo mismo (CARD-149).
        existente.sincronizarEstadoDesdeActivo(dto.isActivo());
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
     * Simula qué items del carrito cubre la subscripción activa del cliente,
     * sin tocar ninguna fila: hoy es solo una consulta que alimenta al
     * checkout del canal web (tachado y total ajustado).
     *
     * <p>Reglas de elegibilidad (CARD-110 · HU109 CA8, aplicadas por línea):
     * <ul>
     *   <li>Solo {@code tipoProducto = COMIDA} con {@code tamano = "MEDIA"}.</li>
     *   <li>La comida debe existir en el catálogo, tener
     *       {@code tipoComida = FIJA}, {@code estatus = DISPONIBLE} y
     *       {@code precioMedia != null}.</li>
     * </ul>
     *
     * <p>El cupo sale de {@code comidasPorDia} y se consume en el orden en
     * que llegan los items. Si hoy está fuera de {@code [fechaInicio,
     * fechaExpiracion]} o no cae en un día habilitado del paquete, el cupo
     * del día es 0 (la subscripción se devuelve como activa pero no cubre
     * nada: el frontend puede explicar el motivo con el DTO de /mi-activa).
     *
     * <p>Descuenta lo que la suscripción ya gastó hoy en otros pedidos
     * ({@code suscripcion_consumo}), así que {@code cupoDiario} es el restante real
     * y no el nominal del paquete.
     *
     * <p>Fuente autoritativa del monto: {@code comida.precioMedia} de la
     * entidad, no un precio que mande el cliente — así, cuando este endpoint
     * se reuse para persistir el descuento en el pedido, la UI ya habrá
     * visto el mismo número.
     */
    @Transactional(readOnly = true)
    public SimularSuscripcionResponseDTO simular(String uuidCliente, SimularSuscripcionRequestDTO request) {
        SimularSuscripcionResponseDTO response = new SimularSuscripcionResponseDTO();
        response.setItems(new ArrayList<>());
        response.setMontoTotalCubierto(BigDecimal.ZERO);
        response.setTieneSubscripcionActiva(false);
        response.setCupoDiario(0);

        // Echo "vacío" para cada item: así el front puede mapear itemId → cobertura
        // sin ramas especiales cuando no hay subscripción o el día no aplica.
        List<SimularSuscripcionRequestDTO.Item> itemsRequest = request != null ? request.getItems() : null;
        if (itemsRequest != null) {
            for (SimularSuscripcionRequestDTO.Item item : itemsRequest) {
                response.getItems().add(
                        new SimularSuscripcionResponseDTO.ItemCobertura(item.getItemId(), 0, BigDecimal.ZERO));
            }
        }

        if (uuidCliente == null || uuidCliente.isBlank()) return response;

        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        var opt = suscripcionSemanalRepository
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        uuidCliente, hoy);

        if (opt.isEmpty()) return response;

        SuscripcionSemanal sub = opt.get();
        response.setTieneSubscripcionActiva(true);
        response.setIdSuscripcionSemanal(sub.getIdSuscripcionSemanal());

        // Fuera del rango o día no habilitado → cupo 0, items echo tal cual.
        // El findFirst… ya exige fechaExpiracion >= hoy; falta la cota inferior.
        LocalDate inicio = sub.getFechaInicio();
        if (inicio != null && hoy.isBefore(inicio)) return response;

        Set<DiaSemana> habilitados = parsearDias(sub.getDiasHabilitados());
        if (!habilitados.isEmpty() && !habilitados.contains(DiaSemana.desde(hoy.getDayOfWeek()))) {
            return response;
        }

        // Cupo REAL: el del paquete menos lo que ya se gasto hoy en otros pedidos.
        // Antes se devolvia el nominal y el carrito prometia cobertura que el dia ya
        // no tenia; es la regla «no acumulable por dia» que la HU03 dejo pendiente y
        // que recien ahora tiene contra que contarse (tabla suscripcion_consumo).
        int cupoRestante = pedidoSuscripcion.cupoDisponible(sub, hoy, 0);
        response.setCupoDiario(cupoRestante);

        if (itemsRequest == null || itemsRequest.isEmpty() || cupoRestante <= 0) return response;

        // Pre-carga de comidas elegibles: hacer N lookups por línea gastaría una
        // consulta por item, y el carrito puede traer 6–8 sin sorpresa.
        Set<Integer> idsComida = itemsRequest.stream()
                .filter(i -> i.getTipoProducto() == CategoriaProducto.COMIDA)
                .filter(i -> i.getTamano() != null && "MEDIA".equalsIgnoreCase(i.getTamano().trim()))
                .map(SimularSuscripcionRequestDTO.Item::getIdProducto)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Integer, Comida> comidasPorId = idsComida.isEmpty()
                ? Map.of()
                : comidaRepository.findAllById(idsComida).stream()
                        .collect(Collectors.toMap(Comida::getIdComida, c -> c));

        BigDecimal total = BigDecimal.ZERO;
        // response.getItems() ya trae el echo en el mismo orden; mutamos cada
        // ItemCobertura para no perder el paralelismo con itemsRequest.
        List<SimularSuscripcionResponseDTO.ItemCobertura> coberturas = response.getItems();
        for (int i = 0; i < itemsRequest.size(); i++) {
            SimularSuscripcionRequestDTO.Item item = itemsRequest.get(i);
            SimularSuscripcionResponseDTO.ItemCobertura cobertura = coberturas.get(i);

            if (cupoRestante <= 0) continue;
            if (item.getTipoProducto() != CategoriaProducto.COMIDA) continue;
            if (item.getTamano() == null || !"MEDIA".equalsIgnoreCase(item.getTamano().trim())) continue;
            if (item.getIdProducto() == null) continue;
            if (item.getCantidad() == null || item.getCantidad() <= 0) continue;

            Comida comida = comidasPorId.get(item.getIdProducto());
            if (comida == null) continue;
            if (comida.getTipoComida() != TipoComida.FIJA) continue;
            if (comida.getEstatus() != Estatus.DISPONIBLE) continue;
            if (comida.getPrecioMedia() == null) continue;

            int unidades = Math.min(item.getCantidad(), cupoRestante);
            // El mismo precio efectivo que usan CatalogoPedidoService.calcularTotal y
            // PedidoSuscripcionService: con descuento activo la linea se cobra al
            // precio rebajado, y cubrir el de lista descontaria mas de lo que vale.
            BigDecimal precioEfectivo = comida.isDescuentoActivo() && comida.getPrecioDescuento() != null
                    ? comida.getPrecioDescuento()
                    : comida.getPrecioMedia();
            BigDecimal monto = precioEfectivo.multiply(BigDecimal.valueOf(unidades));
            cobertura.setCantidadCubierta(unidades);
            cobertura.setMontoCubierto(monto);
            cupoRestante -= unidades;
            total = total.add(monto);
        }

        response.setMontoTotalCubierto(total);
        return response;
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

    /**
     * Todas las subscripciones del cliente que hoy cuentan: activas y pendientes
     * de que la cocina confirme el pago.
     *
     * <p><b>Por qué existe, teniendo {@link #buscarActivaPorUuid}.</b> Esa
     * devuelve una sola y solo si está activa, y con eso el carrito no puede
     * anticipar la respuesta del servidor en dos situaciones reales:
     * <ul>
     *   <li>Una compra <b>pendiente</b> bloquea igual que una activa, pero
     *       {@code mi-activa} no la devuelve: el cliente que cerró el navegador
     *       vuelve, se le ofrece comprar y se lleva un 409.</li>
     *   <li>Con <b>dos paquetes vigentes</b>, {@code findFirst} se queda con el
     *       de vencimiento más lejano y el otro es invisible para la pantalla,
     *       que entonces ofrece comprar algo que el cliente ya tiene.</li>
     * </ul>
     *
     * <p><b>Por qué la clave es la cuenta y no el dispositivo.</b> La regla de
     * "no acumulable" se evalúa por {@code idCuentaClienteWeb} (ver
     * {@link #comprarPaquete}), mientras que {@code mi-activa} consulta por
     * {@code uuid_cliente}, que es del navegador. Un cliente registrado que
     * entra desde otro dispositivo tiene otro uuid: {@code mi-activa} no le
     * devuelve nada, la pantalla le ofrece comprar y el servidor lo rechaza.
     * Acá manda la cuenta cuando existe, para que el front vea el mismo
     * conjunto que decide el 409. Sin cuenta —visitante que compró como
     * invitado— se cae al uuid, que es lo único que hay.
     *
     * <p>No filtra por {@code activo} a propósito: quién bloquea y quién no lo
     * decide quien consume esto, igual que en {@code comprarPaquete}, que
     * distingue pendiente (bloquea siempre) de activa (bloquea salvo en la
     * ventana de renovación).
     */
    @Transactional(readOnly = true)
    public List<SuscripcionSemanalResponseDTO> listarVigentesOPendientes(
            Integer idCuentaClienteWeb, String uuidCliente) {
        java.time.LocalDate hoy = java.time.LocalDate.now(Constants.ZONA_MERIDA);
        List<SuscripcionSemanal> encontradas;
        if (idCuentaClienteWeb != null) {
            encontradas = suscripcionSemanalRepository
                    .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                            idCuentaClienteWeb, hoy);
        } else if (uuidCliente != null && !uuidCliente.isBlank()) {
            encontradas = suscripcionSemanalRepository
                    .findByUuidClienteAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                            uuidCliente, hoy);
        } else {
            return List.of();
        }
        return encontradas.stream().map(this::toResponseDTO).toList();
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
     *
     * <p><b>La subscripción se crea inactiva.</b> El pago se acuerda fuera del
     * sistema y la cocina la activa a mano desde el panel. Dos consecuencias que
     * conviene tener presentes:
     * <ul>
     *   <li>{@code /web/suscripciones/mi-activa} no la devuelve hasta que la
     *       activen: esa consulta exige {@code activo=true}.</li>
     *   <li>La validación HU03 de "no acumulable" mira activas <b>y</b> pendientes,
     *       justamente para que una compra sin confirmar no deje comprar de nuevo
     *       (CARD-147).</li>
     * </ul>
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

        // HU03 (CARD-147): bloquea acumular el MISMO paquete. Se aplica siempre que
        // haya cuenta web asociada (sin importar origen) para que un admin que compra
        // a nombre de un registrado tampoco acumule.
        //
        // La regla es por paquete, no por cliente: tener el semanal no impide comprar
        // uno distinto. Y mira tanto las activas como las pendientes, porque desde
        // CARD-146 la compra nace inactiva y, si solo mirara el flag, el cliente
        // podria comprar el mismo paquete muchas veces mientras la cocina no llega
        // a ver la primera.
        if (dto.getIdCuentaClienteWeb() != null) {
            LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
            suscripcionSemanalRepository
                    .findFirstByIdCuentaClienteWebAndIdPaqueteTemplateAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                            dto.getIdCuentaClienteWeb(), template.getIdPaqueteTemplate(), hoy)
                    .ifPresent(existente -> {
                        // Pendiente de pago: no hay nada que renovar todavia, la cocina
                        // ni siquiera la confirmo. Bloquea sin ventana.
                        if (!existente.isActivo()) {
                            throw new BusinessException(
                                    "Ya compraste '" + template.getNombre() + "' y está pendiente de que la"
                                            + " cocina confirme tu pago. Coordínalo con ellos antes de comprar"
                                            + " de nuevo.",
                                    HttpStatus.CONFLICT, ErrorCode.SUBSCRIPCION_YA_ACTIVA);
                        }
                        // Activa: se deja renovar recien cuando le queda un dia o menos.
                        // isAfter y no isBefore: si expira hoy o manana ya entra en la
                        // ventana, asi el cliente puede encadenar sin quedarse un dia sin
                        // servicio esperando a que caduque.
                        if (existente.getFechaExpiracion().isAfter(hoy.plusDays(1))) {
                            throw new BusinessException(
                                    "Ya tienes '" + template.getNombre() + "' activa hasta "
                                            + existente.getFechaExpiracion()
                                            + ". Podrás renovarla el día antes de que venza.",
                                    HttpStatus.CONFLICT, ErrorCode.SUBSCRIPCION_YA_ACTIVA);
                        }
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
                // Nace INACTIVA a proposito. El cobro no ocurre dentro del sistema: el
                // cliente arregla el pago con la cocina por WhatsApp, en efectivo o por
                // transferencia, y es la cocina la que la activa a mano desde el panel
                // de mobile cuando el dinero le llega. Antes nacia activa y cualquiera
                // podia consumir una suscripcion sin haber pagado, hasta que alguien lo
                // notara y la apagara. No hay plazo ni proceso automatico: el switch de
                // la pantalla de suscripciones es el unico que la enciende.
                .activo(false)
                .estado(EstadoSuscripcion.PENDIENTE_PAGO)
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
        Map<CategoriaProducto, Map<Integer, String>> nombres =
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
        // Delega en Constants para que la simulacion del checkout y el consumo que
        // persiste PedidoSuscripcionService lean el CSV con el mismo parser: si
        // divergieran, el carrito podria prometer un dia que el cobro no reconoce.
        return Constants.parsearDiasSemana(csv);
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
        // Las filas legacy anteriores a la V76 ya quedaron pobladas por la migracion,
        // pero una entidad construida en memoria (tests, flujos que no pasan por el
        // builder) puede traerlo en null: se deriva del flag para no exponer un hueco.
        dto.setEstado(entidad.getEstado() != null
                ? entidad.getEstado()
                : (entidad.isActivo() ? EstadoSuscripcion.ACTIVA : EstadoSuscripcion.PENDIENTE_PAGO));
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
