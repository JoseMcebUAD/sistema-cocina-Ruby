package com.cocinarubi.domain.service.web;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoHorario;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.CodigoClienteRepository;
import com.cocinarubi.dao.HorarioAtencionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.TarifaEspecialRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.CodigoCliente;
import com.cocinarubi.domain.entity.HorarioAtencion;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.Ruta;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.AltaDemandaService;
import com.cocinarubi.domain.service.CatalogoPedidoService;
import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.domain.service.PedidoOfertaService;
import com.cocinarubi.domain.service.PedidoSuscripcionService;
import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;
import com.cocinarubi.event.ws.PedidoWebActualizadoEvent;
import com.cocinarubi.event.ws.TipoEventoWeb;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.PedidoDomicilioDTO;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.MercadoPagoPreferenceResponseDTO;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoConfirmationImp;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoValidationImp;
import com.cocinarubi.util.HashUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Variante de {@link PedidoService} para pedidos originados desde la web del cliente.
 * Agrega validaciones de sesión, ventana de edición y horario de modalidad (domicilio / pick-up).
 * Capa: Service — lógica de negocio específica del canal WEB.
 */
@Service
public class PedidoWebService extends PedidoService {

    /**
     * Ventana de prórroga del canal WEB. El pedido queda guardado pero no se
     * propaga al dashboard ni se imprime hasta que expiran estos minutos; durante
     * ese tiempo el cliente puede editarlo desde "Mis pedidos".
     */
    public static final int VENTANA_CONFIRMACION_MINUTOS = 3;

    private static final Map<DayOfWeek, String> DIA_SEMANA = Map.of(
            DayOfWeek.MONDAY,    "L",
            DayOfWeek.TUESDAY,   "M",
            DayOfWeek.WEDNESDAY, "X",
            DayOfWeek.THURSDAY,  "J",
            DayOfWeek.FRIDAY,    "V",
            DayOfWeek.SATURDAY,  "S",
            DayOfWeek.SUNDAY,    "D"
    );

    private final PedidoRepository pedidoRepository;
    private final ClienteRepository clienteRepository;
    private final HorarioAtencionRepository horarioRepo;
    private final RutaService rutaService;
    private final HttpServletRequest httpRequest;
    private final CodigoClienteRepository codigoClienteRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MercadoPagoService mercadoPagoService;
    private final AltaDemandaService altaDemandaService;

    public PedidoWebService(PedidoRepository pedidoRepository,
                            PedidoValidationImp pedidoValidation,
                            PedidoConfirmationImp pedidoConfirmation,
                            PedidoMapper pedidoMapper,
                            CatalogoPedidoService catalogoPedido,
                            ApplicationEventPublisher eventPublisher,
                            TarifaEspecialRepository tarifaEspecialRepository,
                            PedidoOfertaService pedidoOferta,
                            PedidoSuscripcionService pedidoSuscripcion,
                            ClienteRepository clienteRepository,
                            HorarioAtencionRepository horarioRepo,
                            RutaService rutaService,
                            HttpServletRequest httpRequest,
                            CodigoClienteRepository codigoClienteRepository,
                            MercadoPagoService mercadoPagoService,
                            AltaDemandaService altaDemandaService) {
        super(pedidoRepository, pedidoValidation, pedidoConfirmation, pedidoMapper,
                catalogoPedido, eventPublisher, tarifaEspecialRepository, pedidoOferta,
                pedidoSuscripcion);
        this.pedidoRepository = pedidoRepository;
        this.clienteRepository = clienteRepository;
        this.horarioRepo = horarioRepo;
        this.rutaService = rutaService;
        this.httpRequest = httpRequest;
        this.codigoClienteRepository = codigoClienteRepository;
        this.eventPublisher = eventPublisher;
        this.mercadoPagoService = mercadoPagoService;
        this.altaDemandaService = altaDemandaService;
    }

    /**
     * Cierra la ventana de prórroga de un lote de pedidos: sella su
     * {@code confirmadoCocinaEn}, dispara un único {@link PedidoWebActualizadoEvent}
     * para refrescar el dashboard mobile y un {@link PedidoAutoImpresionJefaEvent}
     * por cada pedido en EFECTIVO o MERCADO_PAGO para que la jefa imprima su ticket.
     *
     * <p>Lo llama {@code VentanaConfirmacionScheduler} cuando detecta pedidos cuyo
     * sello de creación supera {@link #VENTANA_CONFIRMACION_MINUTOS}. El broadcast
     * STOMP sale una sola vez por ciclo aunque se confirmen N pedidos, para no
     * inundar al cliente del WebSocket con N copias del mismo "pedidos cambiaron".</p>
     *
     * <p>HU37: MERCADO_PAGO se imprime aquí (no en el webhook) para que el ticket
     * llegue al mismo tiempo que el pedido aparece en la cola de cocina.</p>
     */
    @Transactional
    public void confirmarACocina(List<Pedido> pedidos) {
        if (pedidos == null || pedidos.isEmpty()) return;

        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_MERIDA);
        for (Pedido pedido : pedidos) {
            pedido.setConfirmadoCocinaEn(ahora);
        }
        pedidoRepository.saveAll(pedidos);

        // Un único evento con los N ids del batch — el listener desgrana un delta NUEVO por pedido
        List<Integer> idsConfirmados = pedidos.stream().map(Pedido::getIdPedido).toList();
        eventPublisher.publishEvent(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, idsConfirmados));

        // HU37: auto-impresión para EFECTIVO y MERCADO_PAGO al sellar la ventana.
        // MP difiere la impresión al scheduler (en vez de disparar al webhook) para
        // que el ticket llegue al mismo tiempo que el pedido aparece en la cola.
        for (Pedido pedido : pedidos) {
            if (MetodoPago.EFECTIVO.equals(pedido.getMetodoPagoPrincipal())
                    || MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal())) {
                eventPublisher.publishEvent(
                        new PedidoAutoImpresionJefaEvent(this, pedido.getIdPedido()));
            }
        }
    }

    @Override
    @Transactional
    public PedidoResponseDTO save(PedidoRequestDTO dto) {
        // CA4/CA6: bloquear pedido web si la cocina está en modo alta demanda
        if (altaDemandaService.getEstado()) {
            throw new BusinessException(
                    "No es posible confirmar pedidos en este momento: la cocina está en modo alta demanda",
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ErrorCode.ALTA_DEMANDA);
        }
        String uuidAutenticado = verificarTokenWeb(dto);
        // Evita que el cliente cree pedidos a nombre de otro cliente enviando uuidCliente en el body
        dto.setUuidCliente(uuidAutenticado);
        verificarHorarioModalidad(dto);
        verificarRutaGeneral(dto);
        verificarUbicacionDomicilio(dto);
        aplicarTarifaCodigoCliente(dto);
        return super.save(dto);
    }

    @Override
    @Transactional
    public PedidoResponseDTO update(int id, PedidoRequestDTO dto) {
        String uuidAutenticado = verificarTokenWeb(dto);
        verificarOwnership(id, uuidAutenticado);
        // Evita que el cliente cambie el uuidCliente del pedido desde el body
        dto.setUuidCliente(uuidAutenticado);
        verificarMetodoPagoInmutable(id, dto);
        verificarVentanaEdicion(id);
        // HU34: una vez confirmado el pago MP solo se puede tocar el comentario.
        // Si cumple la condicion, el guard valida y el short-circuit evita que
        // super.update clear-and-repopulate las lineas (podria recalcular precio
        // y romper el monto ya cobrado al cliente).
        Pedido persistido = pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));
        if (esMercadoPagoPagado(persistido)) {
            verificarSoloCambioComentario(persistido, dto);
            persistido.setComentario(dto.getComentario());
            pedidoRepository.save(persistido);
            // Vuelve a pasar por findById del parent para reutilizar el mapper
            // (pedidoMapper es private en PedidoService) y garantizar DTO coherente.
            return findById(id);
        }
        verificarHorarioModalidad(dto);
        verificarRutaGeneral(dto);
        verificarUbicacionDomicilio(dto);
        aplicarTarifaCodigoCliente(dto);
        PedidoResponseDTO resultado = super.update(id, dto);
        // CA7: si el pedido es MP y aún no fue aprobado, la preference anterior quedó
        // "huérfana" (MP la expira sola a los 30 min); se genera una nueva con el monto
        // actualizado y se expone el initPoint para que el front redirija al cliente.
        if (MetodoPago.MERCADO_PAGO.equals(resultado.getMetodoPagoPrincipal()) && !resultado.isPagado()) {
            Pedido pedidoActualizado = pedidoRepository.findById(id)
                    .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));
            MercadoPagoPreferenceResponseDTO pref = mercadoPagoService.crearPreferencePedido(pedidoActualizado);
            resultado.setNuevoInitPointMP(pref.getInitPoint());
        }
        return resultado;
    }

    /**
     * Valida el horario de atención según los tipos de ítem que contiene el pedido.
     * Si el pedido lleva desayunos verifica el turno DESAYUNO; si lleva comidas verifica
     * COMIDAS; si lleva ambos verifica los dos turnos. Ítems neutros (básicos, productos
     * cocina, paquetes) sin desayunos ni comidas se validan contra COMIDAS por defecto.
     */
    private void verificarHorarioModalidad(PedidoRequestDTO dto) {
        ZonedDateTime ahora = ZonedDateTime.now(Constants.ZONA_MERIDA);
        String diaSemana = DIA_SEMANA.get(ahora.getDayOfWeek());
        LocalTime horaActual = ahora.toLocalTime();

        boolean tieneDesayunos = !dto.getDesayunos().isEmpty();
        boolean tieneComidas = !dto.getComidas().isEmpty();

        if (tieneDesayunos) {
            verificarTurno(TipoHorario.DESAYUNO, diaSemana, horaActual, dto.getTipoPedido());
        }
        if (tieneComidas || !tieneDesayunos) {
            verificarTurno(TipoHorario.COMIDAS, diaSemana, horaActual, dto.getTipoPedido());
        }
    }

    /**
     * Consulta el registro {@code HorarioAtencion} para el tipo y día dados y lanza
     * {@link BusinessException} si el turno no existe, está cerrado o la hora actual
     * cae fuera de la ventana configurada.
     */
    private void verificarTurno(TipoHorario tipoHorario, String diaSemana,
                                 LocalTime horaActual, TipoPedido tipoPedido) {
        // HorarioAtencionRepository: busca el turno del día para el tipo de horario indicado
        HorarioAtencion horario = horarioRepo
                .findByTipoHorarioAndDiaSemana(tipoHorario, diaSemana)
                .orElseThrow(() -> new BusinessException(
                        "No hay servicio de " + nombreLegible(tipoPedido) + " disponible hoy",
                        HttpStatus.UNPROCESSABLE_ENTITY));

        if (!horario.isAtendiendo()) {
            throw new BusinessException(
                    "El servicio no está disponible en este momento",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        LocalTime inicio = horario.getHoraInicioAtencionComidas();
        LocalTime cierre = horario.getHoraCierreAtencionComidas();

        if (horaActual.isBefore(inicio) || !horaActual.isBefore(cierre)) {
            throw new BusinessException(
                    "La modalidad para " + nombreLegible(tipoPedido)
                            + " no está disponible fuera del horario de atención ("
                            + inicio + " – " + cierre + ")",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * Si el pedido es DOMICILIO y el DTO incluye coordenadas, verifica que el punto
     * esté dentro del polígono de la ruta declarada. Evita que el cliente envíe una
     * idRuta que no corresponde a su ubicación real.
     */
    private void verificarUbicacionDomicilio(PedidoRequestDTO dto) {
        if (!TipoPedido.DOMICILIO.equals(dto.getTipoPedido())) return;
        PedidoDomicilioDTO dom = dto.getDomicilio();
        if (dom == null || dom.getLatitud() == null || dom.getLongitud() == null) return;
        // Clientes con código especial no están sujetos a validación geográfica por polígono
        if (dom.getCodigo() != null && !dom.getCodigo().isBlank()) return;

        Ruta ruta = rutaService.findEntityById(dom.getIdRuta());
        // JTS: X = longitud, Y = latitud
        Point punto = new GeometryFactory().createPoint(
                new Coordinate(dom.getLongitud().doubleValue(), dom.getLatitud().doubleValue()));

        if (!ruta.getBoundary().covers(punto)) {
            throw new BusinessException(
                    "La ubicación indicada no se encuentra dentro de la zona de reparto seleccionada",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * Si el pedido es DOMICILIO y el DTO incluye un código de cliente,
     * verifica que exista y esté DISPONIBLE, luego sustituye la tarifa del domicilio
     * por la tarifaEspecial registrada en el código.
     */
    private void aplicarTarifaCodigoCliente(PedidoRequestDTO dto) {
        if (!TipoPedido.DOMICILIO.equals(dto.getTipoPedido())) return;
        PedidoDomicilioDTO dom = dto.getDomicilio();
        if (dom == null || dom.getCodigo() == null || dom.getCodigo().isBlank()) return;

        CodigoCliente codigo = codigoClienteRepository.findByCodigoCliente(dom.getCodigo())
                .orElseThrow(() -> new BusinessException(
                        "El código de cliente '" + dom.getCodigo() + "' no existe",
                        HttpStatus.NOT_FOUND));

        if (!Estatus.DISPONIBLE.equals(codigo.getEstatus())) {
            throw new BusinessException(
                    "El código de cliente '" + dom.getCodigo() + "' no está disponible",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        // CodigoCliente: sustituye la tarifa enviada por el frontend con la tarifa especial del código
        dom.setTarifa(codigo.getTarifaEspecial());
    }

    /**
     * La ruta "General" está reservada para clientes con código especial.
     * Rechaza el pedido si se selecciona esa ruta sin haber provisto un código de cliente.
     */
    private void verificarRutaGeneral(PedidoRequestDTO dto) {
        if (!TipoPedido.DOMICILIO.equals(dto.getTipoPedido())) return;
        PedidoDomicilioDTO dom = dto.getDomicilio();
        if (dom == null || dom.getIdRuta() == null) return;

        Ruta ruta = rutaService.findEntityById(dom.getIdRuta());
        if ("General".equalsIgnoreCase(ruta.getNombre())
                && (dom.getCodigo() == null || dom.getCodigo().isBlank())) {
            throw new BusinessException(
                    "La ruta General solo está disponible para clientes con código especial",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * Garantiza que ambos campos del método de pago sean inmutables desde el canal
     * web una vez creado el pedido. Compara con {@link Objects#equals} para cerrar
     * dos puertas traseras: (1) el cliente que envía {@code null} en el DTO no
     * puede borrar el valor persistido, porque {@code super.update()} sobreescribe
     * los dos campos sin discriminar; (2) {@code metodoPagoSecundario} se protege
     * con la misma regla que el principal porque la HU habla de "método de pago"
     * en general. Cocina/jefa siguen pudiendo corregirlos vía
     * {@code PATCH /pedido/{id}/metodo-pago} porque ese endpoint no pasa por aquí.
     *
     * <p>Excepción CA5: se permite cambiar {@code MERCADO_PAGO} → {@code TRANSFERENCIA}
     * mientras el pago no haya sido aprobado ({@code pagado = false}). En ese estado
     * el pedido aún no llegó a cocina y el cliente puede optar por otra vía de pago.
     * El método secundario sigue siendo inmutable en todos los casos.</p>
     */
    private void verificarMetodoPagoInmutable(int id, PedidoRequestDTO dto) {
        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));
        // CA5: único cambio de método permitido en canal WEB
        if (MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal())
                && !pedido.isPagado()
                && MetodoPago.TRANSFERENCIA.equals(dto.getMetodoPagoPrincipal())) {
            if (!Objects.equals(dto.getMetodoPagoSecundario(), pedido.getMetodoPagoSecundario())) {
                throw new BusinessException(
                        "El método de pago no se puede modificar una vez confirmado el pedido",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            return;
        }
        if (!Objects.equals(dto.getMetodoPagoPrincipal(), pedido.getMetodoPagoPrincipal())
                || !Objects.equals(dto.getMetodoPagoSecundario(), pedido.getMetodoPagoSecundario())) {
            throw new BusinessException(
                    "El método de pago no se puede modificar una vez confirmado el pedido",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * La ventana se cierra cuando {@code confirmadoCocinaEn} queda con valor: ese
     * sello lo pone el scheduler justo al expirar los 3 min y es la señal
     * autoritativa de que el pedido ya salió a cocina. Comparar con la hora actual
     * sería redundante y abriría una grieta entre el límite del cliente y el del
     * servidor cuando sus relojes difieren.
     */
    private void verificarVentanaEdicion(int id) {
        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));

        if (pedido.getConfirmadoCocinaEn() != null) {
            throw new BusinessException(
                    "No es posible modificar el pedido: ya fue enviado a cocina (ventana de "
                            + VENTANA_CONFIRMACION_MINUTOS + " minutos cerrada)",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * HU34 — un pedido es "MercadoPago pagado" cuando su método de pago
     * principal es {@link MetodoPago#MERCADO_PAGO} y el webhook ya marcó
     * {@code pagado = true}. En ese estado solo el comentario es editable.
     */
    private boolean esMercadoPagoPagado(Pedido pedido) {
        return MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal())
                && pedido.isPagado();
    }

    /**
     * HU34 CA3 — rechaza cualquier cambio que no sea exclusivamente al campo
     * {@code comentario} cuando el pedido ya fue pagado con MercadoPago.
     * Compara el {@link PedidoRequestDTO} contra el estado persistido en
     * términos de tipoPedido, conteo de líneas de cada tipo y presencia/ruta
     * del domicilio. No compara contenido fino de cada línea: el frontend
     * (ver editarPedidoPage) está diseñado para enviar el body idéntico al
     * original con solo el {@code comentario} actualizado; esta validación
     * cubre manipulaciones manuales del payload.
     */
    private void verificarSoloCambioComentario(Pedido pedido, PedidoRequestDTO dto) {
        boolean cambioTipo = !Objects.equals(dto.getTipoPedido(), pedido.getTipoPedido());
        boolean cambioLineas =
                dto.getComidas().size() != pedido.getComidasPedido().size()
                        || dto.getDesayunos().size() != pedido.getDesayunosPedido().size()
                        || dto.getBasicos().size() != pedido.getBasicosPedido().size()
                        || dto.getProductosCocina().size() != pedido.getProductosCocina().size();
        boolean cambioDomicilio = cambioDomicilio(pedido, dto);
        if (cambioTipo || cambioLineas || cambioDomicilio) {
            throw new BusinessException(
                    "El pedido ya fue pagado. Solo se puede modificar el comentario del pedido.",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    /**
     * Detecta cambios en la sección de domicilio del DTO respecto al pedido
     * persistido. Considera un cambio tanto agregar/quitar el bloque como
     * modificar la {@code idRuta} declarada.
     */
    private boolean cambioDomicilio(Pedido pedido, PedidoRequestDTO dto) {
        PedidoDomicilioDTO domDto = dto.getDomicilio();
        boolean dtoTraeDomicilio = domDto != null;
        boolean persistidoTieneDomicilio = pedido.getPedidoDomicilio() != null;
        if (dtoTraeDomicilio != persistidoTieneDomicilio) return true;
        if (!dtoTraeDomicilio) return false;
        // Ambos presentes: la idRuta es la única señal de "cambio" que el
        // cliente podría manipular; coordenadas o dirección las reseteamos
        // en la UI reducida y no se comparan contra lo persistido.
        Integer idPersistida = pedido.getPedidoDomicilio().getRuta() != null
                ? pedido.getPedidoDomicilio().getRuta().getIdRuta()
                : null;
        return !Objects.equals(domDto.getIdRuta(), idPersistida);
    }

    private String nombreLegible(TipoPedido tipo) {
        return switch (tipo) {
            case PICK_UP -> "recoger";
            default -> tipo.name().toLowerCase();
        };
    }

    /** Valida que el token sea de origen WEB y no esté expirado. Devuelve el UUID del cliente autenticado. */
    private String verificarTokenWeb(PedidoRequestDTO dto) {
        if (!PedidoCreadoDesde.WEB.equals(dto.getPedidoCreadoDesde())) {
            throw new BusinessException(
                    "Este endpoint solo acepta pedidos de origen WEB", HttpStatus.BAD_REQUEST);
        }

        // ClienteSessionFilter ya autentico y expuso el Cliente en el request attribute.
        // Si esta presente lo usamos directamente y evitamos un lookup adicional.
        Object attr = httpRequest.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (attr instanceof Cliente c && c.getTokenExpiracion() != null
                && !c.getTokenExpiracion().isBefore(LocalDateTime.now())) {
            return c.getUuidCliente();
        }

        // Fallback: si el filtro no corrio (paths cambian, tests), autenticamos aqui.
        String tokenPlano = extraerTokenPlano();
        if (tokenPlano == null) {
            throw new BusinessException("Token de sesión requerido", HttpStatus.UNAUTHORIZED);
        }
        // HashUtils: el token en el request es plano; en BD solo vive su hash SHA-256
        Optional<Cliente> clienteOpt = clienteRepository.findBySessionTokenHash(HashUtils.sha256Hex(tokenPlano));

        if (clienteOpt.isEmpty()
                || clienteOpt.get().getTokenExpiracion() == null
                || clienteOpt.get().getTokenExpiracion().isBefore(LocalDateTime.now())) {
            throw new BusinessException("Token de sesión inválido o expirado", HttpStatus.UNAUTHORIZED);
        }

        return clienteOpt.get().getUuidCliente();
    }

    /** Extrae el token plano desde la cookie {@code session_token} o el header {@code Authorization}. */
    private String extraerTokenPlano() {
        if (httpRequest.getCookies() != null) {
            for (Cookie c : httpRequest.getCookies()) {
                if (ClienteSessionFilter.SESSION_COOKIE.equals(c.getName())
                        && c.getValue() != null && !c.getValue().isBlank()) {
                    return c.getValue();
                }
            }
        }
        String header = httpRequest.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String bearer = header.substring(7).trim();
            if (!bearer.isEmpty()) return bearer;
        }
        return null;
    }

    /**
     * Devuelve el detalle de un pedido verificando que pertenezca al cliente autenticado.
     * Usado por {@code GET /web/pedidos/{id}} para el polling de pago MercadoPago.
     */
    @Transactional(readOnly = true)
    public PedidoResponseDTO findByIdParaCliente(int id, String uuidCliente) {
        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));
        if (!uuidCliente.equals(pedido.getUuidCliente())) {
            throw new BusinessException("No tienes permiso para ver este pedido", HttpStatus.FORBIDDEN);
        }
        return findById(id);
    }

    /**
     * Elimina un pedido propio del cliente dentro de la ventana de edicion de 3 minutos (HU35).
     *
     * A diferencia de {@link #verificarOwnership(int, String)}, que devuelve 403 al detectar
     * un pedido ajeno, aqui devolvemos 404 en ambos casos (inexistente o ajeno) para no
     * revelar que el pedido existe a un atacante que prueba IDs (CA5).
     *
     * Reglas:
     * - CA2: si {@code confirmadoCocinaEn != null} la ventana ya cerro -> 409.
     * - CA3/CA4: defensa del backend. El front bloquea el DELETE cuando MP esta pagado,
     *   pero si alguien saltea esa barrera respondemos 409 — el reembolso se coordina
     *   por WhatsApp fuera del sistema.
     * - Los sellos de suscripcion, lineas del pedido y domicilio se borran solos por
     *   {@code ON DELETE CASCADE} (ver V1 y V80). El cupo del dia se libera automaticamente
     *   porque se calcula por {@code SUM(unidades)} sobre {@code suscripcion_consumo}.
     */
    @Transactional
    public void eliminar(int id, String uuidCliente) {
        // findById + check de ownership fundidos: la excepcion con el mismo mensaje en
        // ambos caminos es intencional (CA5: no revelar existencia).
        Pedido pedido = pedidoRepository.findById(id)
                .filter(p -> uuidCliente.equals(p.getUuidCliente()))
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));

        if (pedido.getConfirmadoCocinaEn() != null) {
            throw new BusinessException(
                    "La ventana para cancelar el pedido ya cerró. Contacta a la cocina.",
                    HttpStatus.CONFLICT);
        }

        // Defensa del backend: el front ya evita llegar aca para MP pagado (CA4),
        // pero si alguien forja la request respondemos 409 en vez de borrar un pedido ya cobrado.
        if (MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal()) && pedido.isPagado()) {
            throw new BusinessException(
                    "No se puede eliminar un pedido ya pagado. Contacta a la cocina.",
                    HttpStatus.CONFLICT);
        }

        // CA3: si hay preference MP pendiente, se invalida antes del delete. Los errores MP se
        // swallow dentro del metodo para que la eliminacion no dependa de la disponibilidad de MP.
        if (MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal()) && !pedido.isPagado()) {
            mercadoPagoService.invalidarPreference(pedido);
        }

        pedidoRepository.deleteById(id);

        // PedidoWebSocketListener escucha este evento con @TransactionalEventListener AFTER_COMMIT,
        // asi que el delta ELIMINADO solo se emite si el delete fue efectivamente commiteado.
        eventPublisher.publishEvent(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ELIMINADO, id));
    }

    /** Verifica que el pedido pertenezca al cliente autenticado antes de permitir la modificación. */
    private void verificarOwnership(int id, String uuidAutenticado) {
        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));
        if (!uuidAutenticado.equals(pedido.getUuidCliente())) {
            throw new BusinessException("No tienes permiso para modificar este pedido", HttpStatus.FORBIDDEN);
        }
    }
}
