package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.TarifaEspecialRepository;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.PedidoTarifaEspecial;
import com.cocinarubi.domain.entity.TarifaEspecial;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.model.ConsumoSuscripcionAplicacion;
import com.cocinarubi.domain.model.OfertaAplicacion;
import com.cocinarubi.event.ws.PedidoWebActualizadoEvent;
import com.cocinarubi.event.ws.TipoEventoWeb;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.PedidoMetodoPagoDTO;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoConfirmationImp;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoValidationImp;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Gestiona el ciclo de vida transaccional del {@link Pedido}: creación,
 * consulta, actualización, marcado de impresión y eliminación.
 *
 * <p>Delega en {@link CatalogoPedidoService} la resolución de referencias de catálogo,
 * en {@link PedidoValidationImp} la validación estructural, y en {@link PedidoOfertaService}
 * toda la lógica de detección y persistencia de ofertas. La aplicación de ofertas sigue
 * un two-phase save: Phase 1 construye y persiste el pedido con sus líneas
 * ({@code saveAndFlush}); Phase 2 usa los IDs generados para persistir
 * {@code OfertaPedido}/{@code OfertaPedidoLinea}.</p>
 */
@Service
public class PedidoService {

    private final PedidoRepository pedidoRepository;
    private final PedidoValidationImp pedidoValidation;
    private final PedidoConfirmationImp pedidoConfirmation;
    private final PedidoMapper pedidoMapper;
    private final CatalogoPedidoService catalogoPedido;
    private final ApplicationEventPublisher eventPublisher;
    private final TarifaEspecialRepository tarifaEspecialRepository;
    private final PedidoOfertaService pedidoOferta;
    private final PedidoSuscripcionService pedidoSuscripcion;

    public PedidoService(PedidoRepository pedidoRepository,
            PedidoValidationImp pedidoValidation,
            PedidoConfirmationImp pedidoConfirmation,
            PedidoMapper pedidoMapper,
            CatalogoPedidoService catalogoPedido,
            ApplicationEventPublisher eventPublisher,
            TarifaEspecialRepository tarifaEspecialRepository,
            PedidoOfertaService pedidoOferta,
            PedidoSuscripcionService pedidoSuscripcion) {
        this.pedidoRepository = pedidoRepository;
        this.pedidoValidation = pedidoValidation;
        this.pedidoConfirmation = pedidoConfirmation;
        this.pedidoMapper = pedidoMapper;
        this.catalogoPedido = catalogoPedido;
        this.eventPublisher = eventPublisher;
        this.tarifaEspecialRepository = tarifaEspecialRepository;
        this.pedidoOferta = pedidoOferta;
        this.pedidoSuscripcion = pedidoSuscripcion;
    }

    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> findAll() {
        return pedidoRepository.findAllParaCocina().stream()
                .map(pedidoMapper::toResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PedidoResponseDTO findById(int id) {
        return pedidoMapper.toResponseDTO(findEntityById(id));
    }

    /**
     * Carga el DTO de un pedido para los deltas STOMP del canal WEB, usando un
     * {@code @EntityGraph} que evita el N+1 que haría {@code findById} al recorrer
     * {@code comidasPedido}, {@code basicosPedido}, etc. desde el mapper.
     *
     * <p>Devuelve {@link java.util.Optional#empty()} si el pedido fue borrado entre
     * el commit y el fire del listener (coalesce + AFTER_COMMIT dejan una ventana
     * pequeña pero real), para que el caller decida si silenciar el delta.</p>
     */
    @Transactional(readOnly = true)
    public java.util.Optional<PedidoResponseDTO> findDtoParaDeltaWeb(int id) {
        return pedidoRepository.findByIdConRelaciones(id).map(pedidoMapper::toResponseDTO);
    }

    @Transactional
    public PedidoResponseDTO save(PedidoRequestDTO dto) {
        pedidoValidation.validarPost(dto);
        if (!dto.isSaltarConfirmacion()) {
            pedidoConfirmation.validarPost(dto);
        }

        // Phase 1 — construir pedido en memoria
        Pedido pedido = construirPedido(dto);
        poblarLineas(pedido, dto);

        // Detectar/validar ofertas y excluir sus comidas del conteo de volumen
        List<OfertaAplicacion> aplicaciones = pedidoOferta.detectar(pedido, dto);
        catalogoPedido.aplicarDescuentoVolumen(pedido, pedidoOferta.extraerComidasConsumidas(aplicaciones));

        // Cobertura de la suscripción semanal del cliente. Va después de las ofertas
        // porque se calcula sobre el precio efectivo de cada línea, y antes del total
        // porque es un descuento más, no un ajuste posterior. El cliente no la pide ni
        // manda montos: sale de su uuid y de los precios del catálogo.
        List<ConsumoSuscripcionAplicacion> consumos = pedidoSuscripcion.detectar(pedido);

        // Precio base (líneas + domicilio) – ahorro de ofertas – cobertura de suscripción
        pedido.setPrecioFinalOrden(
                catalogoPedido.calcularTotal(pedido)
                        .subtract(pedidoOferta.sumarAhorros(aplicaciones))
                        .subtract(pedidoSuscripcion.sumarCobertura(consumos)));

        // Tarifas especiales (solo en save; update preserva el snapshot)
        List<String> mensajesTarifas = aplicarTarifasActivas(pedido);

        // Pedidos no-MP: el monto recibido es el precio final. Para MERCADO_PAGO se
        // setea al aprobar el webhook en MercadoPagoService.aplicarAprobacionPedido.
        if (pedido.getMetodoPagoPrincipal() != MetodoPago.MERCADO_PAGO) {
            pedido.setMontoRecibido(pedido.getPrecioFinalOrden());
        }

        // Phase 1 save — IDs de líneas disponibles tras el flush
        Pedido guardado = pedidoRepository.saveAndFlush(pedido);

        // Phase 2 — construir y asociar OfertaPedido/OfertaPedidoLinea con IDs reales
        guardado = pedidoOferta.guardar(guardado, aplicaciones);
        // Mismo tiempo que las ofertas: las filas de consumo apuntan a las líneas, que
        // recién tienen id después del flush de arriba.
        pedidoSuscripcion.guardar(guardado, consumos);

        PedidoResponseDTO response = pedidoMapper.toResponseDTO(guardado);
        response.setMontoCubiertoSuscripcion(pedidoSuscripcion.sumarCobertura(consumos));
        if (!mensajesTarifas.isEmpty()) {
            response.setTarifasAplicadas(mensajesTarifas);
        }
        // Los pedidos WEB entran en una ventana de prórroga de 3 min (confirmadoCocinaEn = null):
        // no se propagan al dashboard de cocina ni se imprimen hasta que el scheduler
        // (VentanaConfirmacionScheduler) los libere, por eso aquí no se publica nada.
        return response;
    }

    @Transactional
    public PedidoResponseDTO update(int id, PedidoRequestDTO dto) {
        pedidoValidation.validarPost(dto);
        if (!dto.isSaltarConfirmacion()) {
            pedidoConfirmation.validarPost(dto);
        }
        Pedido existente = findEntityById(id);
        existente.setMetodoPagoPrincipal(dto.getMetodoPagoPrincipal());
        existente.setMetodoPagoSecundario(dto.getMetodoPagoSecundario());
        existente.setTipoPedido(dto.getTipoPedido());
        existente.setPedidoCreadoDesde(dto.getPedidoCreadoDesde());
        existente.setPagoClientePrincipal(dto.getPagoClientePrincipal());
        existente.setUuidCliente(dto.getUuidCliente());
        // Si el DTO no trae nombre (o viene en blanco) se preserva el snapshot persistido:
        // sobrescribir con null reintroducía el bug de V78 — el mapper caería al fallback
        // de Cliente.nombre y el pedido perdería su identidad congelada.
        String nombreNormalizado = normalizarNombreCliente(dto.getNombreCliente());
        if (nombreNormalizado != null) {
            existente.setNombreCliente(nombreNormalizado);
        }
        existente.setComentario(dto.getComentario());

        // Limpiar todas las líneas para re-construir desde el DTO
        existente.getComidasPedido().clear();
        existente.getDesayunosPedido().clear();
        existente.getBasicosPedido().clear();
        existente.getProductosCocina().clear();
        existente.getOfertasPedido().clear();

        poblarLineas(existente, dto);

        List<OfertaAplicacion> aplicaciones = pedidoOferta.detectar(existente, dto);
        catalogoPedido.aplicarDescuentoVolumen(existente, pedidoOferta.extraerComidasConsumidas(aplicaciones));

        // La cobertura se recalcula sobre las líneas nuevas, pero excluyendo del cupo
        // gastado lo que este mismo pedido ya tenía registrado: si contara, editar un
        // pedido dentro de la ventana de 3 min se comería el cupo dos veces y la
        // segunda pasada saldría sin descuento.
        List<ConsumoSuscripcionAplicacion> consumos =
                pedidoSuscripcion.detectar(existente, id);

        BigDecimal total = catalogoPedido.calcularTotal(existente)
                .subtract(pedidoOferta.sumarAhorros(aplicaciones))
                .subtract(pedidoSuscripcion.sumarCobertura(consumos));

        // Las tarifas especiales se preservan como snapshot inmutable del momento del alta
        BigDecimal sumaTarifas = existente.getTarifasEspeciales().stream()
                .map(PedidoTarifaEspecial::getPrecioTarifa)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        existente.setPrecioFinalOrden(total.add(sumaTarifas));
        if (existente.getMetodoPagoPrincipal() != MetodoPago.MERCADO_PAGO) {
            existente.setMontoRecibido(existente.getPrecioFinalOrden());
        }

        // Phase 1 save
        Pedido guardado = pedidoRepository.saveAndFlush(existente);

        // Phase 2
        guardado = pedidoOferta.guardar(guardado, aplicaciones);
        pedidoSuscripcion.guardar(guardado, consumos);

        PedidoResponseDTO response = pedidoMapper.toResponseDTO(guardado);
        response.setMontoCubiertoSuscripcion(pedidoSuscripcion.sumarCobertura(consumos));
        return response;
    }

    /**
     * Intenta marcar el pedido como impreso de forma atómica (0→1).
     * Retorna true si se otorgó el cambio, false si ya estaba impreso.
     */
    @Transactional
    public boolean marcarImpreso(int id) {
        Pedido pedido = findEntityById(id);
        int filasAfectadas = pedidoRepository.marcarImpresoSiNoImpreso(id);
        boolean otorgado = filasAfectadas > 0;
        if (otorgado && PedidoCreadoDesde.WEB.equals(pedido.getPedidoCreadoDesde())) {
            eventPublisher.publishEvent(new PedidoWebActualizadoEvent(this, TipoEventoWeb.IMPRESO, id));
        }
        return otorgado;
    }

    @Transactional
    public void marcarPagado(int id) {
        Pedido pedido = findEntityById(id);
        if (pedido.getMetodoPagoPrincipal() == MetodoPago.MERCADO_PAGO) {
            throw new BusinessException(
                "Este pedido se paga automáticamente al acreditarse en MercadoPago",
                HttpStatus.UNPROCESSABLE_ENTITY
            );
        }
        pedido.setPagado(true);
        pedidoRepository.save(pedido);
    }

    @Transactional
    public PedidoResponseDTO actualizarMetodoPago(int id, PedidoMetodoPagoDTO dto) {
        Pedido pedido = findEntityById(id);
        pedido.setMetodoPagoPrincipal(dto.getMetodoPagoPrincipal());
        if (dto.getMetodoPagoSecundario() != null) {
            pedido.setMetodoPagoSecundario(dto.getMetodoPagoSecundario());
        }
        if (dto.getPagoClientePrincipal() != null) {
            pedido.setPagoClientePrincipal(dto.getPagoClientePrincipal());
        }
        if (dto.getPagado() != null) {
            pedido.setPagado(dto.getPagado());
        } else {
            pedido.setPagado(true);
        }
        Pedido guardado = pedidoRepository.save(pedido);
        if (PedidoCreadoDesde.WEB.equals(guardado.getPedidoCreadoDesde())) {
            eventPublisher.publishEvent(
                    new PedidoWebActualizadoEvent(this, TipoEventoWeb.ACTUALIZADO, guardado.getIdPedido()));
        }
        return pedidoMapper.toResponseDTO(guardado);
    }

    @Transactional
    public void delete(int id) {
        Pedido pedido = findEntityById(id);
        boolean eraWebSinImprimir = PedidoCreadoDesde.WEB.equals(pedido.getPedidoCreadoDesde())
                && !pedido.isImpreso();
        pedidoRepository.deleteById(id);
        if (eraWebSinImprimir) {
            eventPublisher.publishEvent(new PedidoWebActualizadoEvent(this, TipoEventoWeb.ELIMINADO, id));
        }
    }

    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> findWebSinImprimir() {
        LocalDateTime inicioDia = LocalDate.now(Constants.ZONA_MERIDA).atStartOfDay();
        LocalDateTime finDia = inicioDia.plusDays(1).minusNanos(1);
        return pedidoRepository
                .findByPedidoCreadoDesdeAndImpresoFalseAndFechaExpedicionPedidoBetween(
                        PedidoCreadoDesde.WEB, inicioDia, finDia)
                .stream()
                .map(pedidoMapper::toResponseDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public long contarWebSinImprimir() {
        LocalDateTime inicioDia = LocalDate.now(Constants.ZONA_MERIDA).atStartOfDay();
        LocalDateTime finDia = inicioDia.plusDays(1).minusNanos(1);
        return pedidoRepository.countByPedidoCreadoDesdeAndImpresoFalseAndFechaExpedicionPedidoBetween(
                PedidoCreadoDesde.WEB, inicioDia, finDia);
    }

    /**
     * Trim + colapso de blank a null para el nombre del cliente antes de persistirlo.
     * Evita que la UI muestre strings vacíos o con solo espacios como si fueran nombres,
     * y le permite al mapper confiar en que "no null" significa "hay nombre real".
     */
    private static String normalizarNombreCliente(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private Pedido construirPedido(PedidoRequestDTO dto) {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_MERIDA);
        // Para MP la ventana queda null hasta que el webhook approved la active;
        // el scheduler ignora los NULL y así el pedido no se baja a cocina sin pago.
        LocalDateTime inicioVentana = dto.getMetodoPagoPrincipal() == MetodoPago.MERCADO_PAGO
                ? null
                : ahora;
        return Pedido.builder()
                .metodoPagoPrincipal(dto.getMetodoPagoPrincipal())
                .metodoPagoSecundario(dto.getMetodoPagoSecundario())
                .tipoPedido(dto.getTipoPedido())
                .pedidoCreadoDesde(dto.getPedidoCreadoDesde())
                .pagoClientePrincipal(dto.getPagoClientePrincipal())
                .uuidCliente(dto.getUuidCliente())
                .nombreCliente(normalizarNombreCliente(dto.getNombreCliente()))
                .fechaExpedicionPedido(ahora)
                .fechaInicioVentana(inicioVentana)
                .impreso(false)
                .pagado(false)
                .comentario(dto.getComentario())
                .build();
    }

    /**
     * Agrega las líneas de catálogo al pedido y resuelve el tipo de entrega.
     * No aplica descuento de volumen ni calcula el precio final — eso lo hace el llamador
     * una vez conocidas las ofertas para evitar double-discount.
     */
    private void poblarLineas(Pedido pedido, PedidoRequestDTO dto) {
        PedidoCreadoDesde canal = dto.getPedidoCreadoDesde();
        catalogoPedido.agregarComidas(pedido, dto.getComidas(), canal);
        catalogoPedido.agregarDesayunos(pedido, dto.getDesayunos(), canal);
        catalogoPedido.agregarBasicos(pedido, dto.getBasicos(), canal);
        catalogoPedido.agregarProductosCocina(pedido, dto.getProductosCocina(), canal);
        catalogoPedido.handleTipoPedido(pedido, dto);
    }

    /**
     * Aplica las tarifas especiales activas al pedido (snapshot). Solo actúa cuando el
     * pedido es DOMICILIO. Devuelve los mensajes descriptivos; vacío si no aplica ninguna.
     */
    private List<String> aplicarTarifasActivas(Pedido pedido) {
        boolean esDomicilio = pedido.getPedidoDomicilio() != null
                || pedido.getPedidoDomicilioCocina() != null;
        if (!esDomicilio) return List.of();

        List<TarifaEspecial> activas = tarifaEspecialRepository.findByIsActiveTrue();
        if (activas.isEmpty()) return List.of();

        BigDecimal totalTarifas = BigDecimal.ZERO;
        List<String> mensajes = new java.util.ArrayList<>();
        for (TarifaEspecial tarifa : activas) {
            PedidoTarifaEspecial snapshot = PedidoTarifaEspecial.builder()
                    .pedido(pedido)
                    .tarifaEspecial(tarifa)
                    .precioTarifa(tarifa.getTarifa())
                    .build();
            pedido.getTarifasEspeciales().add(snapshot);
            totalTarifas = totalTarifas.add(tarifa.getTarifa());
            mensajes.add("Se han agregado $" + tarifa.getTarifa().toPlainString()
                    + " de la tarifa " + tarifa.getNombreTarifa());
        }
        pedido.setPrecioFinalOrden(pedido.getPrecioFinalOrden().add(totalTarifas));
        return mensajes;
    }

    private Pedido findEntityById(int id) {
        return pedidoRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        "Pedido no encontrado con id: " + id, HttpStatus.NOT_FOUND));
    }
}
