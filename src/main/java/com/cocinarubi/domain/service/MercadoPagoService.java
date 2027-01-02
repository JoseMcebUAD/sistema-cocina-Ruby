package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.config.MercadoPagoProperties;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion.TipoEntidad;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.service.web.CarritoCheckoutService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;
import com.cocinarubi.event.ws.PedidoWebActualizadoEvent;
import com.cocinarubi.event.ws.TipoEventoWeb;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.MercadoPagoPreferenceResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.util.MercadoPagoSignatureValidator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferencePaymentMethodsRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.payment.PaymentFeeDetail;
import com.mercadopago.resources.preference.Preference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * Orquesta la integracion con MercadoPago: creacion de preferences (checkout pro)
 * y procesamiento de webhooks. Capa: Service — logica de negocio de pagos MP.
 *
 * <p>Procesar webhook: la firma HMAC se valida afuera del service (controller),
 * aqui asumimos que el {@code paymentId} ya fue verificado. Re-consultamos al SDK
 * con {@code Payment.get(id)} para no confiar en el body del webhook; MP
 * recomienda tratar el webhook como un ping y buscar la verdad en la API.</p>
 */
@Service
public class MercadoPagoService {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoService.class);

    private static final String STATUS_APPROVED = "approved";
    private static final String EXTERNAL_REF_PEDIDO = "PEDIDO_";
    private static final String EXTERNAL_REF_SUSCRIPCION = "SUSCRIPCION_";
    /** Prefijo del external_reference usado por el checkout de carrito (MP Fase 3). */
    static final String EXTERNAL_REF_CARRITO = "CARRITO_";
    private static final String METODO_PAGO_MP = "MERCADO_PAGO";

    private final MercadoPagoProperties mpProperties;
    private final MercadoPagoSignatureValidator signatureValidator;
    private final MercadoPagoTransaccionRepository transaccionRepository;
    private final MercadoPagoTransaccionPersistidor transaccionPersistidor;
    private final PedidoRepository pedidoRepository;
    private final SuscripcionSemanalRepository suscripcionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final ClienteRepository clienteRepository;
    private final CarritoCheckoutService carritoCheckoutService;
    private final PedidoService pedidoService;
    private final ErrorLogService errorLogService;

    public MercadoPagoService(MercadoPagoProperties mpProperties,
                              MercadoPagoSignatureValidator signatureValidator,
                              MercadoPagoTransaccionRepository transaccionRepository,
                              MercadoPagoTransaccionPersistidor transaccionPersistidor,
                              PedidoRepository pedidoRepository,
                              SuscripcionSemanalRepository suscripcionRepository,
                              ApplicationEventPublisher eventPublisher,
                              ObjectMapper objectMapper,
                              ClienteRepository clienteRepository,
                              CarritoCheckoutService carritoCheckoutService,
                              // PedidoWebService extiende PedidoService; sin @Qualifier Spring no sabe cual inyectar.
                              // Para el flujo del webhook queremos el base: PedidoWebService.save() valida
                              // session_token via request attribute y desde webhook no hay request HTTP.
                              @Qualifier("pedidoService") PedidoService pedidoService,
                              ErrorLogService errorLogService) {
        this.mpProperties = mpProperties;
        this.signatureValidator = signatureValidator;
        this.transaccionRepository = transaccionRepository;
        this.transaccionPersistidor = transaccionPersistidor;
        this.pedidoRepository = pedidoRepository;
        this.suscripcionRepository = suscripcionRepository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clienteRepository = clienteRepository;
        this.carritoCheckoutService = carritoCheckoutService;
        this.pedidoService = pedidoService;
        this.errorLogService = errorLogService;
    }

    // Separado para poder mockear la creacion del cliente en tests. Visibilidad
    // public para que el test en otro paquete pueda hacer doReturn(...).when(service)...
    public PreferenceClient newPreferenceClient() {
        return new PreferenceClient();
    }

    // Separado para poder mockear la consulta de Payment en tests. Visibilidad
    // public por la misma razon que newPreferenceClient().
    public Payment findPayment(String paymentId) throws MPException, MPApiException {
        Long id;
        try {
            id = Long.valueOf(paymentId);
        } catch (NumberFormatException e) {
            throw new BusinessException(
                    "payment_id invalido: " + paymentId, HttpStatus.BAD_REQUEST);
        }
        return new com.mercadopago.client.payment.PaymentClient().get(id);
    }

    /**
     * Crea una preference en MP para un pedido. El monto lo calcula el service
     * desde {@code pedido.precioFinalOrden} para que el front no pueda manipularlo.
     */
    public MercadoPagoPreferenceResponseDTO crearPreferencePedido(Pedido pedido) {
        if (pedido == null) {
            throw new BusinessException("Pedido requerido para crear preference", HttpStatus.BAD_REQUEST);
        }
        BigDecimal monto = pedido.getPrecioFinalOrden();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(
                    "El pedido no tiene un precio final valido para iniciar el pago",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        if (pedido.getTipoPedido() == null) {
            throw new BusinessException("El pedido no tiene tipo definido", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        String externalReference = EXTERNAL_REF_PEDIDO + pedido.getIdPedido();
        String titulo = "Cocina Rubí – Pedido #" + pedido.getIdPedido();
        // Switch exhaustivo: el compilador falla si se agrega un valor a TipoPedido sin cubrir aqui
        String descripcion = switch (pedido.getTipoPedido()) {
            case DOMICILIO -> "Entrega a domicilio";
            case PICK_UP   -> "Para recoger en sucursal";
            case MOSTRADOR -> "Pago de orden de alimentos";
        };
        return crearPreference(externalReference, titulo, descripcion, monto);
    }

    /**
     * Crea una preference en MP para un carrito web antes de registrar el Pedido (MP Fase 3).
     *
     * <p>A diferencia de {@link #crearPreferencePedido(Pedido)}, no hay un Pedido en BD
     * todavia: la preference se cotiza desde el {@code carrito_activo} persistido en
     * {@code cliente.carrito_activo} (Card 134) y el Pedido se crea recien cuando el
     * webhook reciba el pago aprobado (Card 136). El {@code external_reference} lleva
     * el {@code uuid_cliente} con prefijo {@code CARRITO_} para que el webhook sepa que
     * debe construir el Pedido desde el carrito en lugar de actualizar uno existente.</p>
     *
     * <p>Contrato del JSON del carrito: debe exponer un campo top-level
     * {@code precioFinalOrden} (BigDecimal &gt; 0) y {@code metodoPagoPrincipal} con valor
     * {@code "MERCADO_PAGO"}. El frontend ya calcula este total para mostrarlo al cliente.
     * La validacion de que ese total coincide con la suma real de productos la hace
     * {@code CarritoCheckoutService} al crear el Pedido tras el webhook (Card 136); aqui
     * se usa como cotizacion para la preference.</p>
     *
     * @throws BusinessException con {@code 400 BAD_REQUEST} si el cliente o el JSON del
     *         carrito son nulos/blancos; {@code 422 UNPROCESSABLE_ENTITY} si el JSON esta
     *         mal formado, no tiene {@code precioFinalOrden} numerico &gt; 0, o
     *         {@code metodoPagoPrincipal} no es {@code MERCADO_PAGO}; {@code 502 BAD_GATEWAY}
     *         si la llamada al SDK de MP falla.
     */
    public MercadoPagoPreferenceResponseDTO crearPreferenceCarrito(Cliente cliente, String carritoJson) {
        if (cliente == null || cliente.getUuidCliente() == null || cliente.getUuidCliente().isBlank()) {
            throw new BusinessException("Cliente requerido para crear preference", HttpStatus.BAD_REQUEST);
        }
        if (carritoJson == null || carritoJson.isBlank()) {
            throw new BusinessException(
                    "No hay carrito activo para iniciar el pago",
                    HttpStatus.BAD_REQUEST);
        }

        JsonNode carrito;
        try {
            // objectMapper: parsea el blob opaco solo para extraer total y metodo;
            // la estructura del carrito la define el frontend y el backend no la valida.
            carrito = objectMapper.readTree(carritoJson);
        } catch (JsonProcessingException e) {
            log.warn("Carrito activo mal formado para uuid={}: {}", cliente.getUuidCliente(), e.getOriginalMessage());
            throw new BusinessException(
                    "El carrito guardado esta mal formado",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        JsonNode metodoNode = carrito.get("metodoPagoPrincipal");
        if (metodoNode == null || !METODO_PAGO_MP.equals(metodoNode.asText())) {
            throw new BusinessException(
                    "El carrito no esta configurado para pagarse con MercadoPago",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        JsonNode totalNode = carrito.get("precioFinalOrden");
        if (totalNode == null || !totalNode.isNumber()) {
            throw new BusinessException(
                    "El carrito no tiene precio final para iniciar el pago",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        // Jackson parsea "150.00" como double → decimalValue() devuelve scale 1 (150.0).
        // MP y MXN trabajan con 2 decimales: normalizar scale para que el unitPrice enviado
        // sea estable y coincida con el total que el front mostró al cliente.
        BigDecimal monto = totalNode.decimalValue().setScale(2, java.math.RoundingMode.HALF_UP);
        if (monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(
                    "El precio del carrito debe ser mayor a cero",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        String externalReference = EXTERNAL_REF_CARRITO + cliente.getUuidCliente();
        String titulo = "Cocina Rubí – Pedido web";
        String descripcion = "Pago de carrito previo al registro del pedido";
        return crearPreference(externalReference, titulo, descripcion, monto);
    }

    /**
     * Crea una preference en MP para una suscripcion semanal. Base para HU30.
     */
    public MercadoPagoPreferenceResponseDTO crearPreferenceSuscripcion(SuscripcionSemanal suscripcion) {
        if (suscripcion == null) {
            throw new BusinessException("Suscripcion requerida", HttpStatus.BAD_REQUEST);
        }
        BigDecimal monto = suscripcion.getPrecioSuscripcion();
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(
                    "La suscripcion no tiene un precio valido para iniciar el pago",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        String externalReference = EXTERNAL_REF_SUSCRIPCION + suscripcion.getIdSuscripcionSemanal();
        String titulo = "Cocina Rubí – Suscripción Semanal #" + suscripcion.getIdSuscripcionSemanal();
        String descripcion = "Suscripción semanal de alimentos";
        return crearPreference(externalReference, titulo, descripcion, monto);
    }

    /**
     * Invalida la preference MP asociada a un pedido antes de eliminarlo.
     *
     * Usada por HU35 al eliminar el pedido desde /web cuando MP todavia no cobro:
     * si el cliente volviera al link de pago tras la eliminacion, MP responde que
     * la preference expiro en vez de completar un cobro huerfano.
     *
     * Los errores de MP se loggean como warn y se descartan: el pedido se elimina
     * en BD igualmente y {@link #aplicarAprobacionPedido(Long)} tolera approved
     * sobre pedido inexistente.
     */
    public void invalidarPreference(Pedido pedido) {
        if (pedido == null) return;
        Long idPedido = Long.valueOf(pedido.getIdPedido());

        // findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc: misma query que
        // aplicarAprobacionPedido usa para leer el monto neto de la transaccion.
        Optional<MercadoPagoTransaccion> txnOpt = transaccionRepository
                .findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(TipoEntidad.PEDIDO, idPedido);
        if (txnOpt.isEmpty() || txnOpt.get().getPreferenceId() == null) {
            log.info("invalidarPreference: pedido {} no tiene preference registrada, nada que invalidar",
                    idPedido);
            return;
        }

        String preferenceId = txnOpt.get().getPreferenceId();
        try {
            PreferenceRequest request = PreferenceRequest.builder()
                    .expirationDateTo(OffsetDateTime.now(ZoneId.of("America/Merida")).minusMinutes(1))
                    .build();
            newPreferenceClient().update(preferenceId, request);
            log.info("invalidarPreference: preference {} del pedido {} invalidada", preferenceId, idPedido);
        } catch (MPApiException | MPException e) {
            log.warn("invalidarPreference: fallo MP para preference {} del pedido {}: {}",
                    preferenceId, idPedido, e.getMessage());
        }
    }

    private MercadoPagoPreferenceResponseDTO crearPreference(String externalReference,
                                                             String titulo,
                                                             String descripcion,
                                                             BigDecimal monto) {
        PreferenceItemRequest item = PreferenceItemRequest.builder()
                .title(titulo)
                .description(descripcion)
                .quantity(1)
                .currencyId("MXN")
                .unitPrice(monto)
                .build();

        // Forzar pago en una sola exhibicion; sin opciones de meses
        PreferencePaymentMethodsRequest paymentMethods = PreferencePaymentMethodsRequest.builder()
                .installments(1)
                .build();

        String backUrlBase = mpProperties.getBackUrlBase();
        PreferenceBackUrlsRequest backUrls = null;
        if (backUrlBase != null && !backUrlBase.isBlank()) {
            String sep = backUrlBase.endsWith("/") ? "" : "/";
            backUrls = PreferenceBackUrlsRequest.builder()
                    .success(backUrlBase + sep + "confirmacion?ref=" + externalReference)
                    .failure(backUrlBase + sep + "confirmacion?ref=" + externalReference)
                    .pending(backUrlBase + sep + "confirmacion?ref=" + externalReference)
                    .build();
        }

        PreferenceRequest.PreferenceRequestBuilder prefBuilder = PreferenceRequest.builder()
                .items(List.of(item))
                .paymentMethods(paymentMethods)
                .externalReference(externalReference)
                .expires(true)
                .expirationDateTo(OffsetDateTime.now(ZoneId.of("America/Merida")).plusMinutes(30));

        String notificationUrl = mpProperties.getNotificationUrl();
        if (notificationUrl != null && !notificationUrl.isBlank()) {
            prefBuilder.notificationUrl(notificationUrl);
        }
        if (backUrls != null) {
            prefBuilder.backUrls(backUrls).autoReturn("approved");
        }

        try {
            Preference preference = newPreferenceClient().create(prefBuilder.build());
            return MercadoPagoPreferenceResponseDTO.builder()
                    .preferenceId(preference.getId())
                    .initPoint(preference.getInitPoint())
                    .sandboxInitPoint(preference.getSandboxInitPoint())
                    .build();
        } catch (MPApiException e) {
            log.error("MercadoPago create preference api error: status={} ref={}",
                    e.getStatusCode(), externalReference);
            throw new BusinessException(
                    "No se pudo iniciar el pago con MercadoPago", HttpStatus.BAD_GATEWAY);
        } catch (MPException e) {
            log.error("MercadoPago create preference error: ref={} msg={}",
                    externalReference, e.getMessage());
            throw new BusinessException(
                    "No se pudo iniciar el pago con MercadoPago", HttpStatus.BAD_GATEWAY);
        }
    }

    /**
     * Procesa una notificacion de webhook. Valida la firma, re-consulta al SDK
     * y aplica los efectos a Pedido/Suscripcion de forma idempotente.
     *
     * @throws BusinessException con 401 si la firma no valida, 400 si el body es invalido.
     */
    @Transactional
    public void procesarNotificacion(String paymentId, String xSignature, String xRequestId) {
        boolean firmaValida = signatureValidator.validar(
                xSignature, xRequestId, paymentId, mpProperties.getWebhookSecret());
        if (!firmaValida) {
            log.warn("MercadoPago webhook firma invalida: payment_id={} request_id={}",
                    paymentId, xRequestId);
            throw new BusinessException("Firma invalida", HttpStatus.UNAUTHORIZED);
        }

        Payment payment;
        try {
            payment = findPayment(paymentId);
        } catch (MPApiException e) {
            log.warn("MercadoPago Payment.get fallo: payment_id={} status={}",
                    paymentId, e.getStatusCode());
            throw new BusinessException(
                    "No se pudo consultar el pago en MercadoPago", HttpStatus.BAD_GATEWAY);
        } catch (MPException e) {
            log.warn("MercadoPago Payment.get fallo: payment_id={} msg={}",
                    paymentId, e.getMessage());
            throw new BusinessException(
                    "No se pudo consultar el pago en MercadoPago", HttpStatus.BAD_GATEWAY);
        }

        String externalReference = payment.getExternalReference();
        TipoEntidad tipo = parsearTipoEntidad(externalReference);
        Long entidadId = parsearEntidadId(externalReference);

        Optional<MercadoPagoTransaccion> existente =
                transaccionRepository.findByPaymentId(String.valueOf(payment.getId()));
        if (existente.isPresent()
                && existente.get().getStatus() != null
                && existente.get().getStatus().equals(payment.getStatus())) {
            log.info("MercadoPago webhook idempotente: payment_id={} status={} (no se reaplica)",
                    payment.getId(), payment.getStatus());
            return;
        }

        MercadoPagoTransaccion txn = existente.orElseGet(MercadoPagoTransaccion::new);
        txn.setPaymentId(String.valueOf(payment.getId()));
        txn.setExternalReference(externalReference);
        txn.setTipoEntidad(tipo);
        txn.setEntidadId(entidadId);
        txn.setStatus(payment.getStatus());
        txn.setStatusDetail(payment.getStatusDetail());
        txn.setMonto(payment.getTransactionAmount());
        BigDecimal comision = calcularComisionVendedor(payment);
        txn.setMontoComision(comision.compareTo(BigDecimal.ZERO) > 0 ? comision : null);
        // getNetAmount() puede ser null en sandbox o en pagos no aprobados aun;
        // el fallback solo aplica en approved porque en pending/rejected MP no liquida todavia.
        BigDecimal neto = payment.getNetAmount();
        if (neto == null && STATUS_APPROVED.equals(payment.getStatus())
                && payment.getTransactionAmount() != null) {
            neto = payment.getTransactionAmount().subtract(comision);
        }
        txn.setMontoNeto(neto);
        txn.setMoneda(payment.getCurrencyId() != null ? payment.getCurrencyId() : "MXN");
        txn.setPayerEmail(payment.getPayer() != null ? payment.getPayer().getEmail() : null);
        txn.setFechaCreacion(toLocalDateTime(payment.getDateCreated()));
        txn.setFechaAprobacion(toLocalDateTime(payment.getDateApproved()));
        txn.setRawNotification(payment.toString());
        // transaccionPersistidor: REQUIRES_NEW para aislar el DataIntegrityViolationException
        // del UNIQUE(payment_id) de esta transaccion padre; si el save falla, solo se revierte
        // la transaccion interna y esta puede continuar respondiendo 200 idempotente.
        if (!transaccionPersistidor.guardar(txn)) {
            return;
        }

        if (!STATUS_APPROVED.equals(payment.getStatus())) {
            log.info("MercadoPago webhook: estado {} registrado (sin side effects)", payment.getStatus());
            return;
        }

        if (tipo == TipoEntidad.PEDIDO) {
            aplicarAprobacionPedido(entidadId);
        } else if (tipo == TipoEntidad.SUSCRIPCION) {
            aplicarAprobacionSuscripcion(entidadId);
        } else if (tipo == TipoEntidad.CARRITO) {
            String uuidCliente = externalReference.substring(EXTERNAL_REF_CARRITO.length());
            aplicarAprobacionCarrito(uuidCliente);
        }
    }

    /**
     * Crea el Pedido desde {@code cliente.carrito_activo} cuando MP aprueba el pago
     * (MP Fase 3, Card 136).
     *
     * <p>Idempotencia: si {@code carrito_activo} es {@code null} significa que un
     * webhook anterior ya creo el Pedido — salimos sin reintentar. El guard de
     * {@code transaccionRepository.findByPaymentId} en {@link #procesarNotificacion}
     * ya cubre el caso de reentrega del mismo {@code payment_id}; este guard adicional
     * protege contra webhooks con payment_ids distintos sobre el mismo carrito
     * (poco probable pero posible si MP reemite la notificacion con otro id).</p>
     *
     * <p>Comportamiento ante falla: si la construccion del DTO o {@link PedidoService#save}
     * lanzan, se registra en {@code ErrorLog} y {@code carrito_activo} queda intacto para
     * intervencion manual. MP no debe reintentar errores de negocio nuestros — el webhook
     * responde 200 igualmente (manejado por el caller via {@code @Transactional} sin
     * propagar). El dinero ya fue acreditado; la correccion es operacional, no tecnica.</p>
     *
     * <p><b>Nota sobre propagacion transaccional:</b> este metodo corre dentro de la
     * transaccion de {@link #procesarNotificacion} (REQUIRED). No se usa REQUIRES_NEW
     * aqui a proposito: si lo aislaramos y el {@code cliente.save()} final fallara, el
     * Pedido quedaria commiteado pero {@code carrito_activo} sin limpiar, y el siguiente
     * reintento del mismo webhook cortaria por el guard de idempotencia sobre {@code payment_id}
     * dejando el carrito inconsistente para siempre. El all-or-nothing actual asegura que
     * los fallos no atrapados reviertan el Pedido junto con la transaccion MP (persistida
     * aparte via {@code transaccionPersistidor} con REQUIRES_NEW), y el {@code ErrorLog}
     * ya deja rastro para intervencion manual. Si en el futuro se quiere aislar, requiere
     * mover este metodo a otro bean (self-invocation bypassa el proxy AOP) y repensar el
     * contrato de idempotencia junto con tests de integracion con DB.</p>
     */
    private void aplicarAprobacionCarrito(String uuidCliente) {
        // findByUuidClienteForUpdate: SELECT ... FOR UPDATE. Serializa webhooks
        // concurrentes sobre el mismo carrito (distintos payment_id, mismo CARRITO_uuid).
        // El segundo webhook espera hasta que el primero commitea; al desbloquearse ve
        // carrito_activo = null y toma el camino idempotente mas abajo.
        Cliente cliente = clienteRepository.findByUuidClienteForUpdate(uuidCliente).orElse(null);
        if (cliente == null) {
            // Pago aprobado + cliente inexistente = inconsistencia grave (dinero cobrado sin
            // ningun registro local). Se registra en ErrorLog para alertar sin propagar
            // excepcion (MP no debe reintentar).
            log.error("MercadoPago webhook CARRITO aprobado sobre cliente inexistente: uuid={}",
                    uuidCliente);
            errorLogService.registrar("/webhook/mercadopago", "POST",
                    new IllegalStateException(
                            "Cliente inexistente para CARRITO_" + uuidCliente + " con pago aprobado"),
                    null);
            return;
        }
        if (cliente.getCarritoActivo() == null) {
            log.info("MercadoPago webhook CARRITO idempotente: uuid={} sin carrito activo",
                    uuidCliente);
            return;
        }

        PedidoRequestDTO dto;
        try {
            // CarritoCheckoutService: deserializa el blob JSON opaco y fuerza uuidCliente
            // + metodoPagoPrincipal=MERCADO_PAGO + saltarConfirmacion=true
            dto = carritoCheckoutService.construirDtoDesdeCarrito(uuidCliente, cliente.getCarritoActivo());
        } catch (CarritoCheckoutService.CarritoInvalidoException ex) {
            log.error("MercadoPago webhook CARRITO con carrito invalido: uuid={} msg={}",
                    uuidCliente, ex.getMessage());
            errorLogService.registrar("/webhook/mercadopago", "POST", ex, null);
            return;
        }

        PedidoResponseDTO resp;
        try {
            // PedidoService (base): corre validaciones de negocio sin pedir request HTTP.
            // PedidoWebService.save() no sirve aqui: valida session_token via filter attr.
            resp = pedidoService.save(dto);
        } catch (Exception ex) {
            log.error("MercadoPago webhook CARRITO pedidoService.save() fallo: uuid={} msg={}",
                    uuidCliente, ex.getMessage());
            errorLogService.registrar("/webhook/mercadopago", "POST", ex, null);
            return;
        }

        Pedido pedido = pedidoRepository.findById(resp.getIdPedido()).orElse(null);
        if (pedido == null) {
            // Estado inconsistente raro: pedidoService.save() devolvio un idPedido pero
            // findById no lo encuentra (borrado concurrente, cache stale, etc.). El pedido
            // existe pero no podemos marcarlo pagado ni limpiar el carrito. Registrar en
            // ErrorLog y no limpiar carrito — intervencion manual confirma estado real.
            log.error("MercadoPago webhook CARRITO: pedido {} no encontrado tras save() — estado inconsistente",
                    resp.getIdPedido());
            errorLogService.registrar("/webhook/mercadopago", "POST",
                    new IllegalStateException(
                            "Pedido " + resp.getIdPedido() + " no encontrado tras save() en CARRITO_" + uuidCliente),
                    null);
            return;
        }
        pedido.setPagado(true);
        pedido.setMetodoPagoPrincipal(MetodoPago.MERCADO_PAGO);
        // HU33 equivalente para carrito: ventana de edicion arranca al aprobar pago,
        // no al crear el pedido (que es simultaneo en este flujo pero conceptualmente post-pago).
        pedido.setFechaInicioVentana(LocalDateTime.now(Constants.ZONA_MERIDA));
        // monto_recibido = precio_final_orden en este flujo: la transaccion MP se persistio
        // mas arriba en procesarNotificacion y su monto_neto ya es la fuente oficial para
        // liquidaciones; aqui dejamos monto_recibido alineado con el cobro bruto que ve el cliente.
        if (pedido.getMontoRecibido() == null && pedido.getPrecioFinalOrden() != null) {
            pedido.setMontoRecibido(pedido.getPrecioFinalOrden());
        }
        pedidoRepository.save(pedido);

        cliente.setCarritoActivo(null);
        cliente.setCarritoUltimoIdPedido((long) resp.getIdPedido());
        clienteRepository.save(cliente);

        eventPublisher.publishEvent(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.NUEVO, resp.getIdPedido()));
        eventPublisher.publishEvent(new PedidoAutoImpresionJefaEvent(this, resp.getIdPedido()));
        log.info("MercadoPago webhook CARRITO: pedido {} creado desde carrito de uuid={}",
                resp.getIdPedido(), uuidCliente);
    }

    private void aplicarAprobacionPedido(Long idPedido) {
        Pedido pedido = pedidoRepository.findById(idPedido.intValue()).orElse(null);
        if (pedido == null) {
            log.warn("MercadoPago webhook approved sobre pedido inexistente: id={}", idPedido);
            return;
        }
        if (pedido.isPagado()) return;

        pedido.setPagado(true);
        pedido.setMetodoPagoPrincipal(MetodoPago.MERCADO_PAGO);
        // HU33: la ventana de edición del cliente arranca recién ahora,
        // no al crear el pedido (que fue antes del redirect a Checkout Pro).
        pedido.setFechaInicioVentana(LocalDateTime.now(Constants.ZONA_MERIDA));

        // Setear monto_recibido desde la transacción MP aprobada (monto neto tras comisión).
        // Fallback a precio_final_orden si la transacción no tiene monto_neto (ej. sandbox).
        transaccionRepository
                .findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(TipoEntidad.PEDIDO, idPedido)
                .ifPresent(txn -> {
                    BigDecimal neto = txn.getMontoNeto();
                    pedido.setMontoRecibido(
                            neto != null && neto.compareTo(BigDecimal.ZERO) > 0
                                    ? neto
                                    : pedido.getPrecioFinalOrden());
                });

        pedidoRepository.save(pedido);
        // El pedido todavía está en la ventana de prórroga (confirmadoCocinaEn IS NULL),
        // así que no entra a la lista de cocina hasta que el scheduler lo selle; el delta
        // ACTUALIZADO existe para que el cliente mobile refleje pagado=true y el método MP
        // si por algún motivo ya tenía el pedido visible (p.ej. cambio de orden en la cola).
        eventPublisher.publishEvent(
                new PedidoWebActualizadoEvent(this, TipoEventoWeb.ACTUALIZADO, idPedido.intValue()));
        // HU37: la auto-impresión se difiere al VentanaConfirmacionScheduler — imprime
        // junto con la confirmación a cocina (3 min después), igual que EFECTIVO.
        log.info("MercadoPago webhook: pedido {} marcado como pagado", idPedido);
    }

    private void aplicarAprobacionSuscripcion(Long idSuscripcion) {
        SuscripcionSemanal sub = suscripcionRepository.findById(idSuscripcion.intValue()).orElse(null);
        if (sub == null) {
            log.warn("MercadoPago webhook approved sobre suscripcion inexistente: id={}", idSuscripcion);
            return;
        }
        if (sub.isActivo()) return;
        sub.setActivo(true);
        sub.setMetodoPago(MetodoPago.MERCADO_PAGO);
        suscripcionRepository.save(sub);
        log.info("MercadoPago webhook: suscripcion {} activada", idSuscripcion);
    }

    public TipoEntidad parsearTipoEntidad(String externalReference) {
        if (externalReference == null) {
            throw new BusinessException("External reference ausente", HttpStatus.BAD_REQUEST);
        }
        if (externalReference.startsWith(EXTERNAL_REF_PEDIDO)) return TipoEntidad.PEDIDO;
        if (externalReference.startsWith(EXTERNAL_REF_SUSCRIPCION)) return TipoEntidad.SUSCRIPCION;
        if (externalReference.startsWith(EXTERNAL_REF_CARRITO)) return TipoEntidad.CARRITO;
        throw new BusinessException(
                "External reference desconocido: " + externalReference, HttpStatus.BAD_REQUEST);
    }

    /**
     * Devuelve el id numerico del pedido/suscripcion extraido del sufijo. Para
     * {@link TipoEntidad#CARRITO} devuelve {@code null} porque el identificador
     * del carrito es el uuid_cliente (string), no un Long; ese uuid queda en
     * {@code external_reference} y Card 136 lo lee desde ahi.
     */
    public Long parsearEntidadId(String externalReference) {
        if (externalReference != null && externalReference.startsWith(EXTERNAL_REF_CARRITO)) {
            return null;
        }
        int idx = externalReference.indexOf('_');
        if (idx < 0 || idx == externalReference.length() - 1) {
            throw new BusinessException(
                    "External reference mal formado: " + externalReference, HttpStatus.BAD_REQUEST);
        }
        try {
            return Long.valueOf(externalReference.substring(idx + 1));
        } catch (NumberFormatException e) {
            throw new BusinessException(
                    "External reference mal formado: " + externalReference, HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Suma las comisiones que paga el vendedor segun fee_details del pago.
     * fee_payer="seller" identifica los cargos que descuenta MP de la liquidacion.
     */
    private BigDecimal calcularComisionVendedor(Payment payment) {
        List<PaymentFeeDetail> fees = payment.getFeeDetails();
        if (fees == null || fees.isEmpty()) return BigDecimal.ZERO;
        return fees.stream()
                .filter(f -> "seller".equals(f.getFeePayer()) && f.getAmount() != null)
                .map(PaymentFeeDetail::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private LocalDateTime toLocalDateTime(OffsetDateTime odt) {
        return odt != null ? odt.atZoneSameInstant(ZoneId.of("America/Merida")).toLocalDateTime() : null;
    }
}
