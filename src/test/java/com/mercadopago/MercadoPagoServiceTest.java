package com.mercadopago;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.config.MercadoPagoProperties;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion.TipoEntidad;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.service.ErrorLogService;
import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.domain.service.MercadoPagoTransaccionPersistidor;
import com.cocinarubi.domain.service.PedidoService;
import com.cocinarubi.domain.service.web.CarritoCheckoutService;
import com.cocinarubi.event.ws.PedidoAutoImpresionJefaEvent;
import com.cocinarubi.event.ws.PedidoWebActualizadoEvent;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.util.MercadoPagoSignatureValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.resources.preference.Preference;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.payment.PaymentFeeDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MercadoPagoServiceTest {

    @Mock private MercadoPagoProperties mpProperties;
    @Mock private PreferenceClient mockPreferenceClient;
    @Mock private MercadoPagoTransaccionRepository transaccionRepository;
    @Mock private MercadoPagoTransaccionPersistidor transaccionPersistidor;
    @Mock private PedidoRepository pedidoRepository;
    @Mock private SuscripcionSemanalRepository suscripcionRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private ClienteRepository clienteRepository;
    @Mock private CarritoCheckoutService carritoCheckoutService;
    @Mock private PedidoService pedidoService;
    @Mock private ErrorLogService errorLogService;

    private MercadoPagoSignatureValidator signatureValidator;
    private ObjectMapper objectMapper;
    private MercadoPagoService service;

    @BeforeEach
    void setUp() {
        signatureValidator = new MercadoPagoSignatureValidator();
        objectMapper = new ObjectMapper();
        service = spy(new MercadoPagoService(
                mpProperties, signatureValidator, transaccionRepository,
                transaccionPersistidor,
                pedidoRepository, suscripcionRepository, eventPublisher, objectMapper,
                clienteRepository, carritoCheckoutService, pedidoService, errorLogService));
    }

    @Test
    void firmaInvalida_lanza401() {
        when(mpProperties.getWebhookSecret()).thenReturn("un-secreto");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.procesarNotificacion("123", "ts=1,v1=fake", "req-1"));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getHttpStatus());
    }

    @Test
    void pagoApprovedNuevoPedido_marcaPagadoYEmiteEvento() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(99L, "approved", "approved", "PEDIDO_42",
                new BigDecimal("150.00"), new BigDecimal("145.60"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("99")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(42);
        pedido.setPagado(false);
        when(pedidoRepository.findById(42)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId);

        assertTrue(pedido.isPagado());
        assertEquals(MetodoPago.MERCADO_PAGO, pedido.getMetodoPagoPrincipal());
        verify(eventPublisher).publishEvent(any(PedidoWebActualizadoEvent.class));
        assertEquals(new BigDecimal("145.60"), capTxn.getValue().getMontoNeto());
    }

    @Test
    void pagoApproved_montoNetoSeGuardaEnTransaccion() throws Exception {
        String paymentId = "77";
        String secret = "s";
        String reqId = "r2";
        String sig = firmar(paymentId, reqId, "200", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        BigDecimal neto = new BigDecimal("97.30");
        Payment payment = payment(77L, "approved", "approved", "PEDIDO_10",
                new BigDecimal("100.00"), neto);
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("77")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(10);
        pedido.setPagado(false);
        when(pedidoRepository.findById(10)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=200,v1=" + sig, reqId);

        assertEquals(neto, capTxn.getValue().getMontoNeto());
        assertEquals(new BigDecimal("100.00"), capTxn.getValue().getMonto());
    }

    @Test
    void pagoPending_montoNetoPuedeSerNull() throws Exception {
        String paymentId = "88";
        String secret = "s";
        String reqId = "r3";
        String sig = firmar(paymentId, reqId, "300", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        // MP no calcula el neto hasta la aprobacion; getNetAmount() devuelve null en pending
        Payment payment = payment(88L, "pending", "pending_waiting_payment", "PEDIDO_20",
                new BigDecimal("80.00"), null);
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("88")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=300,v1=" + sig, reqId);

        assertNull(capTxn.getValue().getMontoNeto());
        assertEquals("pending", capTxn.getValue().getStatus());
    }

    @Test
    void pagoDuplicadoMismoStatus_esIdempotente() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(99L, "approved", "approved", "PEDIDO_42", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);

        MercadoPagoTransaccion existente = new MercadoPagoTransaccion();
        existente.setPaymentId("99");
        existente.setStatus("approved");
        when(transaccionRepository.findByPaymentId("99")).thenReturn(Optional.of(existente));

        service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId);

        verify(transaccionPersistidor, never()).guardar(any());
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void pagoPending_persisteSinTocarPedido() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(99L, "pending", "pending_waiting_payment",
                "PEDIDO_42", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("99")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> cap = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(cap.capture())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId);

        assertEquals("pending", cap.getValue().getStatus());
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void pagoRejected_persisteSinTocarPedido() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(99L, "rejected", "cc_rejected_insufficient_amount",
                "PEDIDO_42", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("99")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId);

        verify(transaccionPersistidor).guardar(any(MercadoPagoTransaccion.class));
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void pagoPendingLuegoApproved_aplicaAprobacionYActualizaMontoNeto() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        BigDecimal neto = new BigDecimal("145.60");
        Payment payment = payment(99L, "approved", "approved",
                "PEDIDO_42", new BigDecimal("150.00"), neto);
        doReturn(payment).when(service).findPayment(paymentId);

        MercadoPagoTransaccion existente = new MercadoPagoTransaccion();
        existente.setPaymentId("99");
        existente.setStatus("pending");
        when(transaccionRepository.findByPaymentId("99")).thenReturn(Optional.of(existente));
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(42);
        pedido.setPagado(false);
        when(pedidoRepository.findById(42)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId);

        assertTrue(pedido.isPagado());
        verify(eventPublisher).publishEvent(any(PedidoWebActualizadoEvent.class));
        assertEquals(neto, capTxn.getValue().getMontoNeto());
    }

    @Test
    void pagoApproved_duplicado_preservaFechaInicioVentanaOriginal_HU33() throws Exception {
        // Si el webhook approved llega una segunda vez sobre un pedido ya
        // pagado, el service debe entrar a aplicarAprobacionPedido y ejecutar
        // el early-return `if (pedido.isPagado()) return;` SIN tocar
        // fechaInicioVentana. Para forzar ese path necesitamos:
        //  - una transaccion previa con status distinto a "approved" (ej. pending),
        //    asi no sale por la idempotencia de transaccion (linea 243-249 del service);
        //  - el pedido en BD con pagado=true y fechaInicioVentana ya seteada.
        String paymentId = "66";
        String secret = "s";
        String reqId = "rDup";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(66L, "approved", "approved",
                "PEDIDO_88", new BigDecimal("50.00"), new BigDecimal("48.50"));
        doReturn(payment).when(service).findPayment(paymentId);

        // Transaccion previa pending -> no corta idempotencia; el persistidor guarda.
        MercadoPagoTransaccion previa = new MercadoPagoTransaccion();
        previa.setPaymentId("66");
        previa.setStatus("pending");
        when(transaccionRepository.findByPaymentId("66")).thenReturn(Optional.of(previa));
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        // Pedido ya pagado con ventana original intacta: el early-return del
        // service debe dispararse al entrar a aplicarAprobacionPedido.
        java.time.LocalDateTime inicioOriginal = java.time.LocalDateTime.of(2026, 12, 21, 10, 0);
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(88);
        pedido.setPagado(true);
        pedido.setFechaInicioVentana(inicioOriginal);
        when(pedidoRepository.findById(88)).thenReturn(Optional.of(pedido));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        // Early-return golpeado: no se persiste pedido, no se emite evento,
        // y la ventana queda exactamente como estaba.
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
        assertEquals(inicioOriginal, pedido.getFechaInicioVentana(),
                "HU33: webhook duplicado sobre pedido ya pagado no debe reiniciar la ventana");
    }

    // ── HU105/HU37 — Auto-impresion diferida al scheduler ───────────────────

    @Test
    void pagoApproved_noEmitePedidoAutoImpresionJefaEvent_HU37() throws Exception {
        // HU37: la auto-impresión de MERCADO_PAGO se difiere al scheduler;
        // el webhook solo setea pagado + fechaInicioVentana.
        String paymentId = "150";
        String secret = "s";
        String reqId = "r105";
        String sig = firmar(paymentId, reqId, "800", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(150L, "approved", "approved",
                "PEDIDO_200", new BigDecimal("200.00"), new BigDecimal("193.00"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("150")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(200);
        pedido.setPagado(false);
        when(pedidoRepository.findById(200)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=800,v1=" + sig, reqId);

        // Solo PedidoWebActualizadoEvent debe publicarse; PedidoAutoImpresionJefaEvent
        // queda diferido al VentanaConfirmacionScheduler (HU37).
        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void pagoApproved_pedidoYaConfirmadoACocina_noReemiteAutoImpresion_HU37() throws Exception {
        // HU37 — después de que el scheduler llama confirmarACocina (confirmadoCocinaEn set),
        // un webhook posterior de MP no reemite PedidoAutoImpresionJefaEvent.
        // El early-return de isPagado() lo garantiza sin necesidad de chequear confirmadoCocinaEn.
        String paymentId = "160";
        String secret = "s";
        String reqId = "rPostConf";
        String sig = firmar(paymentId, reqId, "900", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(160L, "approved", "approved",
                "PEDIDO_210", new BigDecimal("100.00"), new BigDecimal("96.50"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("160")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(210);
        pedido.setPagado(true);
        // simula que el scheduler ya selló el pedido a cocina antes de este webhook
        pedido.setConfirmadoCocinaEn(LocalDateTime.of(2026, 12, 25, 10, 5));
        when(pedidoRepository.findById(210)).thenReturn(Optional.of(pedido));

        service.procesarNotificacion(paymentId, "ts=900,v1=" + sig, reqId);

        // isPagado() activa el early-return → sin save, sin eventos
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void pagoPending_noEmitePedidoAutoImpresionJefaEvent_HU105() throws Exception {
        String paymentId = "151";
        String secret = "s";
        String reqId = "r105b";
        String sig = firmar(paymentId, reqId, "810", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(151L, "pending", "pending_waiting_payment",
                "PEDIDO_201", new BigDecimal("50.00"), null);
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("151")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=810,v1=" + sig, reqId);

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void pagoRejected_noEmitePedidoAutoImpresionJefaEvent_HU105() throws Exception {
        String paymentId = "152";
        String secret = "s";
        String reqId = "r105c";
        String sig = firmar(paymentId, reqId, "820", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(152L, "rejected", "cc_rejected_insufficient_amount",
                "PEDIDO_202", new BigDecimal("50.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("152")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=820,v1=" + sig, reqId);

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void pagoApproved_duplicado_noReimprime_HU105() throws Exception {
        // Si el webhook approved llega dos veces sobre un pedido ya pagado,
        // el early-return del service evita re-emitir eventos. HU105 requiere
        // idempotencia explicita del evento de impresion.
        String paymentId = "153";
        String secret = "s";
        String reqId = "r105d";
        String sig = firmar(paymentId, reqId, "830", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(153L, "approved", "approved",
                "PEDIDO_203", new BigDecimal("50.00"), new BigDecimal("48.50"));
        doReturn(payment).when(service).findPayment(paymentId);

        MercadoPagoTransaccion previa = new MercadoPagoTransaccion();
        previa.setPaymentId("153");
        previa.setStatus("pending");
        when(transaccionRepository.findByPaymentId("153")).thenReturn(Optional.of(previa));
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(203);
        pedido.setPagado(true); // ya aprobado previamente
        when(pedidoRepository.findById(203)).thenReturn(Optional.of(pedido));

        service.procesarNotificacion(paymentId, "ts=830,v1=" + sig, reqId);

        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void pagoApproved_pedidoInexistente_noLanza_HU33() throws Exception {
        // El service hace `log.warn + return` si findById no devuelve nada.
        // Verifica que no explota ni intenta tocar nada. Impacto bajo pero
        // cierra el unico branch no cubierto de aplicarAprobacionPedido.
        String paymentId = "44";
        String secret = "s";
        String reqId = "rMissing";
        String sig = firmar(paymentId, reqId, "700", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(44L, "approved", "approved",
                "PEDIDO_99", new BigDecimal("30.00"), new BigDecimal("29.00"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("44")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);
        when(pedidoRepository.findById(99)).thenReturn(Optional.empty());

        service.procesarNotificacion(paymentId, "ts=700,v1=" + sig, reqId);

        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void pagoApproved_seteaFechaInicioVentana_HU33() throws Exception {
        String paymentId = "55";
        String secret = "s";
        String reqId = "rHU33";
        String sig = firmar(paymentId, reqId, "500", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(55L, "approved", "approved",
                "PEDIDO_77", new BigDecimal("120.00"), new BigDecimal("115.50"));
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("55")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any())).thenReturn(true);

        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(77);
        pedido.setPagado(false);
        assertNull(pedido.getFechaInicioVentana(),
                "Precondición: pedido MP arranca sin ventana");
        when(pedidoRepository.findById(77)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // El service usa LocalDateTime.now(Constants.ZONA_MERIDA); los bounds
        // deben estar en la MISMA zona o el assert es flaky en CI con zona distinta.
        java.time.LocalDateTime antes = java.time.LocalDateTime.now(Constants.ZONA_MERIDA).minusSeconds(1);
        service.procesarNotificacion(paymentId, "ts=500,v1=" + sig, reqId);
        java.time.LocalDateTime despues = java.time.LocalDateTime.now(Constants.ZONA_MERIDA).plusSeconds(1);

        assertNotNull(pedido.getFechaInicioVentana(),
                "HU33: el webhook approved debe setear fechaInicioVentana");
        assertTrue(!pedido.getFechaInicioVentana().isBefore(antes)
                        && !pedido.getFechaInicioVentana().isAfter(despues),
                "fechaInicioVentana debe caer en el instante del webhook");
    }

    @Test
    void preferencePedidoConMontoNull_lanza422() {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(42);
        pedido.setPrecioFinalOrden(null);
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferencePedido(pedido));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void preferencePedidoConMontoCero_lanza422() {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(42);
        pedido.setPrecioFinalOrden(BigDecimal.ZERO);
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferencePedido(pedido));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void preferencePedidoConMontoNegativo_lanza422() {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(42);
        pedido.setPrecioFinalOrden(new BigDecimal("-50.00"));
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferencePedido(pedido));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void preferencePedidoConTipoPedidoNull_lanza422() {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(42);
        pedido.setPrecioFinalOrden(new BigDecimal("80.00"));
        // tipoPedido queda null — el service debe fallar con mensaje util, no con NPE
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferencePedido(pedido));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void paymentIdNoNumerico_lanza400() {
        when(mpProperties.getWebhookSecret()).thenReturn("s");
        String sig = firmar("abc", "r1", "100", "s");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.procesarNotificacion("abc", "ts=100,v1=" + sig, "r1"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
    }

    @Test
    void externalReferenceMalFormado_lanza400() throws Exception {
        String paymentId = "99";
        String secret = "s";
        String reqId = "r1";
        String sig = firmar(paymentId, reqId, "100", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(99L, "approved", "approved",
                "ALGO_RARO", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.procesarNotificacion(paymentId, "ts=100,v1=" + sig, reqId));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
    }

    @Test
    void netAmountNulo_calculaNetoDesdeFeeSeller() throws Exception {
        String paymentId = "55";
        String secret = "s";
        String reqId = "r5";
        String sig = firmar(paymentId, reqId, "500", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        // Simula sandbox: getNetAmount() = null, pero feeDetails tiene la comision del vendedor
        var fees = java.util.List.of(
                feeDetail("seller", new BigDecimal("3.60")),
                feeDetail("buyer", new BigDecimal("0.00"))   // buyer fee no se descuenta del vendedor
        );
        Payment payment = payment(55L, "approved", "approved", "PEDIDO_30",
                new BigDecimal("100.00"), null, fees);
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("55")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(30);
        pedido.setPagado(false);
        when(pedidoRepository.findById(30)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=500,v1=" + sig, reqId);

        MercadoPagoTransaccion txn = capTxn.getValue();
        assertEquals(new BigDecimal("3.60"), txn.getMontoComision());
        assertEquals(new BigDecimal("96.40"), txn.getMontoNeto());
    }

    @Test
    void comisionYNetoSeGuardanJuntos() throws Exception {
        String paymentId = "56";
        String secret = "s";
        String reqId = "r6";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        // Simula pago real: getNetAmount() viene del SDK y coincide con transaction - fee
        var fees = java.util.List.of(feeDetail("seller", new BigDecimal("2.90")));
        Payment payment = payment(56L, "approved", "approved", "PEDIDO_31",
                new BigDecimal("100.00"), new BigDecimal("97.10"), fees);
        doReturn(payment).when(service).findPayment(paymentId);

        when(transaccionRepository.findByPaymentId("56")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(31);
        pedido.setPagado(false);
        when(pedidoRepository.findById(31)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        MercadoPagoTransaccion txn = capTxn.getValue();
        // Cuando getNetAmount() viene del SDK se usa ese valor directamente
        assertEquals(new BigDecimal("97.10"), txn.getMontoNeto());
        assertEquals(new BigDecimal("2.90"), txn.getMontoComision());
    }

    @Test
    void crearPreferencePedido_installmentsUno() throws Exception {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(7);
        pedido.setPrecioFinalOrden(new BigDecimal("118.00"));
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO);

        Preference mockPref = mock(Preference.class);
        when(mockPref.getId()).thenReturn("pref-7");
        when(mockPref.getInitPoint()).thenReturn("https://mp.com/init");
        when(mockPref.getSandboxInitPoint()).thenReturn("https://sandbox.mp.com/init");

        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        ArgumentCaptor<PreferenceRequest> captor = ArgumentCaptor.forClass(PreferenceRequest.class);
        when(mockPreferenceClient.create(captor.capture())).thenReturn(mockPref);
        when(mpProperties.getBackUrlBase()).thenReturn("");
        when(mpProperties.getNotificationUrl()).thenReturn("");

        service.crearPreferencePedido(pedido);

        PreferenceRequest req = captor.getValue();
        assertEquals(1, req.getPaymentMethods().getInstallments());
    }

    @Test
    void crearPreferencePedido_tituloConAcentoYDescripcionNoNula() throws Exception {
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(7);
        pedido.setPrecioFinalOrden(new BigDecimal("118.00"));
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO);

        Preference mockPref = mock(Preference.class);
        when(mockPref.getId()).thenReturn("pref-7");
        when(mockPref.getInitPoint()).thenReturn("https://mp.com/init");
        when(mockPref.getSandboxInitPoint()).thenReturn("https://sandbox.mp.com/init");

        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        ArgumentCaptor<PreferenceRequest> captor = ArgumentCaptor.forClass(PreferenceRequest.class);
        when(mockPreferenceClient.create(captor.capture())).thenReturn(mockPref);
        when(mpProperties.getBackUrlBase()).thenReturn("");
        when(mpProperties.getNotificationUrl()).thenReturn("");

        service.crearPreferencePedido(pedido);

        PreferenceRequest req = captor.getValue();
        String titulo = req.getItems().get(0).getTitle();
        assertTrue(titulo.contains("Rubí"), "El titulo debe contener acento: " + titulo);
        assertNotNull(req.getItems().get(0).getDescription());
    }

    @Test
    void crearPreferencePedido_descripcionSegunTipoPedido() throws Exception {
        Preference mockPref = mock(Preference.class);
        when(mockPref.getId()).thenReturn("pref-x");
        when(mockPref.getInitPoint()).thenReturn("https://mp.com/init");
        when(mockPref.getSandboxInitPoint()).thenReturn("https://sandbox.mp.com/init");
        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        when(mpProperties.getBackUrlBase()).thenReturn("");
        when(mpProperties.getNotificationUrl()).thenReturn("");

        record Caso(com.cocinarubi.DBConstants.TipoPedido tipo, String descripcionEsperada) {}
        var casos = List.of(
            new Caso(com.cocinarubi.DBConstants.TipoPedido.DOMICILIO, "Entrega a domicilio"),
            new Caso(com.cocinarubi.DBConstants.TipoPedido.PICK_UP,   "Para recoger en sucursal"),
            new Caso(com.cocinarubi.DBConstants.TipoPedido.MOSTRADOR, "Pago de orden de alimentos")
        );

        for (var caso : casos) {
            com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
            pedido.setIdPedido(99);
            pedido.setPrecioFinalOrden(new BigDecimal("50.00"));
            pedido.setTipoPedido(caso.tipo());

            ArgumentCaptor<PreferenceRequest> captor = ArgumentCaptor.forClass(PreferenceRequest.class);
            when(mockPreferenceClient.create(captor.capture())).thenReturn(mockPref);

            service.crearPreferencePedido(pedido);

            String desc = captor.getValue().getItems().get(0).getDescription();
            assertEquals(caso.descripcionEsperada(), desc,
                "Tipo " + caso.tipo() + " debe producir descripcion: " + caso.descripcionEsperada());
        }
    }

    @Test
    void preferencePedidoMostrador_flujoValidoEnService() throws Exception {
        // MOSTRADOR via MP es un edge case (normalmente se paga en efectivo/tarjeta),
        // pero el service no lo rechaza; produce descripcion generica como comportamiento documentado.
        com.cocinarubi.domain.entity.Pedido pedido = new com.cocinarubi.domain.entity.Pedido();
        pedido.setIdPedido(55);
        pedido.setPrecioFinalOrden(new BigDecimal("40.00"));
        pedido.setTipoPedido(com.cocinarubi.DBConstants.TipoPedido.MOSTRADOR);

        Preference mockPref = mock(Preference.class);
        when(mockPref.getId()).thenReturn("pref-55");
        when(mockPref.getInitPoint()).thenReturn("https://mp.com/init");
        when(mockPref.getSandboxInitPoint()).thenReturn("https://sandbox.mp.com/init");
        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        ArgumentCaptor<PreferenceRequest> captor = ArgumentCaptor.forClass(PreferenceRequest.class);
        when(mockPreferenceClient.create(captor.capture())).thenReturn(mockPref);
        when(mpProperties.getBackUrlBase()).thenReturn("");
        when(mpProperties.getNotificationUrl()).thenReturn("");

        service.crearPreferencePedido(pedido);

        assertEquals("Pago de orden de alimentos",
                captor.getValue().getItems().get(0).getDescription());
    }

    // --- helpers ---

    private static String firmar(String dataId, String reqId, String ts, String secret) {
        String payload = "id:" + dataId + ";request-id:" + reqId + ";ts:" + ts + ";";
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : out) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Crea un {@link Payment} de prueba inyectando por reflexion. El SDK solo expone
     * getters; para los tests basta con que {@code getId}/{@code getStatus}/etc devuelvan
     * valores conocidos.
     */
    private static Payment payment(Long id, String status, String statusDetail,
                                   String externalRef, BigDecimal monto) throws Exception {
        return payment(id, status, statusDetail, externalRef, monto, null);
    }

    private static Payment payment(Long id, String status, String statusDetail,
                                   String externalRef, BigDecimal monto,
                                   BigDecimal netAmount) throws Exception {
        return payment(id, status, statusDetail, externalRef, monto, netAmount, null);
    }

    private static Payment payment(Long id, String status, String statusDetail,
                                   String externalRef, BigDecimal monto,
                                   BigDecimal netAmount,
                                   java.util.List<PaymentFeeDetail> fees) throws Exception {
        Payment p = new Payment();
        set(p, "id", id);
        set(p, "status", status);
        set(p, "statusDetail", statusDetail);
        set(p, "externalReference", externalRef);
        set(p, "transactionAmount", monto);
        set(p, "netAmount", netAmount);
        set(p, "feeDetails", fees);
        set(p, "currencyId", "MXN");
        set(p, "dateCreated", OffsetDateTime.now());
        if ("approved".equals(status)) set(p, "dateApproved", OffsetDateTime.now());
        return p;
    }

    private static PaymentFeeDetail feeDetail(String feePayer, BigDecimal amount) throws Exception {
        PaymentFeeDetail f = new PaymentFeeDetail();
        set(f, "feePayer", feePayer);
        set(f, "amount", amount);
        return f;
    }

    private static void set(Object target, String field, Object value) throws Exception {
        java.lang.reflect.Field f = findField(target.getClass(), field);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static java.lang.reflect.Field findField(Class<?> c, String name) throws Exception {
        Class<?> cur = c;
        while (cur != null) {
            try { return cur.getDeclaredField(name); }
            catch (NoSuchFieldException e) { cur = cur.getSuperclass(); }
        }
        throw new NoSuchFieldException(name);
    }

    // ── CARD-135: checkout MP desde carrito (MP Fase 3) ──────────────────────

    @Test
    void parsearTipoEntidad_prefijoCarrito_retornaCarrito() {
        assertEquals(TipoEntidad.CARRITO, service.parsearTipoEntidad("CARRITO_abc-123-def"));
    }

    @Test
    void parsearEntidadId_prefijoCarrito_retornaNull() {
        // El uuid no es Long: el metodo debe reconocerlo y devolver null sin lanzar.
        assertNull(service.parsearEntidadId("CARRITO_abc-123-def"));
    }

    @Test
    void parsearEntidadId_prefijoPedido_siguePartiendoAlLong() {
        // Regresion: el cambio para CARRITO no debe romper el flujo PEDIDO existente.
        assertEquals(42L, service.parsearEntidadId("PEDIDO_42"));
    }

    @Test
    void crearPreferenceCarrito_carritoNulo_lanza400() {
        Cliente cliente = clienteConUuid("uuid-1");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_carritoBlanco_lanza400() {
        Cliente cliente = clienteConUuid("uuid-1");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, "   "));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_jsonMalFormado_lanza422() {
        Cliente cliente = clienteConUuid("uuid-1");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, "{no-json"));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_metodoPagoDistintoMP_lanza422() {
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"EFECTIVO\",\"precioFinalOrden\":100.00}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_sinPrecioFinal_lanza422() {
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\"}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_precioCero_lanza422() {
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":0}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_precioNegativo_lanza422() {
        // El test de precio cero cubre `== 0`; este fija el camino `< 0` para que un
        // refactor que cambie `<= 0` a `< 0` no deje pasar montos negativos silenciosamente.
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":-50.00}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_precioComoString_lanza422() {
        // JsonNode.isNumber() distingue "150.00" (String) de 150.00 (Number); si un
        // refactor cambiara a `.asDouble() > 0`, el String parsearia y pasaria.
        // Este test fija la intencion: solo se aceptan numeros JSON, no strings.
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":\"150.00\"}";
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getHttpStatus());
    }

    @Test
    void crearPreferenceCarrito_mpError_lanza502() throws Exception {
        // Cubre el catch block de MPException: cuando el SDK de MP falla, el service
        // debe convertirlo a 502 BAD_GATEWAY (no 500 generico).
        // Uso MPException en vez de MPApiException porque el constructor de este
        // ultimo llama response.getStatusCode() en el momento de construir el mock,
        // forzando mas plumbing sin beneficio funcional — ambos cat chess devuelven 502.
        Cliente cliente = clienteConUuid("uuid-1");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":100.00}";

        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        when(mockPreferenceClient.create(any(PreferenceRequest.class)))
                .thenThrow(new com.mercadopago.exceptions.MPException("MP api error"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.crearPreferenceCarrito(cliente, carrito));
        assertEquals(HttpStatus.BAD_GATEWAY, ex.getHttpStatus());
    }

    @Test
    void aplicarAprobacionCarrito_carritoValido_creaPedidoYLimpia() throws Exception {
        // Flujo feliz end-to-end: webhook approved con external_reference=CARRITO_<uuid>,
        // el cliente tiene carrito_activo, PedidoService.save crea pedido ok. Verificar
        // que carrito_activo queda null, carrito_ultimo_id_pedido se escribe y los
        // eventos se emiten.
        String paymentId = "601";
        String secret = "s";
        String reqId = "r-cart-ok";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(601L, "approved", "approved",
                "CARRITO_uuid-happy", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("601")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-happy");
        cliente.setCarritoActivo("{\"tipoPedido\":\"PICK_UP\"}");
        when(clienteRepository.findByUuidClienteForUpdate("uuid-happy")).thenReturn(Optional.of(cliente));

        com.cocinarubi.presentation.dto.request.PedidoRequestDTO dto =
                new com.cocinarubi.presentation.dto.request.PedidoRequestDTO();
        when(carritoCheckoutService.construirDtoDesdeCarrito(eq("uuid-happy"), any())).thenReturn(dto);

        com.cocinarubi.presentation.dto.response.PedidoResponseDTO resp =
                mock(com.cocinarubi.presentation.dto.response.PedidoResponseDTO.class);
        when(resp.getIdPedido()).thenReturn(888);
        when(pedidoService.save(dto)).thenReturn(resp);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(888);
        pedido.setPrecioFinalOrden(new BigDecimal("150.00"));
        when(pedidoRepository.findById(888)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        assertTrue(pedido.isPagado());
        assertEquals(MetodoPago.MERCADO_PAGO, pedido.getMetodoPagoPrincipal());
        assertNotNull(pedido.getFechaInicioVentana());
        assertNull(cliente.getCarritoActivo(),
                "El carrito_activo debe limpiarse tras crear el pedido");
        assertEquals(888L, cliente.getCarritoUltimoIdPedido(),
                "carrito_ultimo_id_pedido debe escribirse para que Card 137 lo vea");
        verify(eventPublisher).publishEvent(any(PedidoWebActualizadoEvent.class));
        verify(eventPublisher).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
        // Regresion: debe usarse el lock pesimista para serializar webhooks concurrentes.
        // Si alguien cambia a findByUuidCliente (sin lock) vuelve la race condition.
        verify(clienteRepository).findByUuidClienteForUpdate("uuid-happy");
        verify(clienteRepository, never()).findByUuidCliente("uuid-happy");
    }

    @Test
    void aplicarAprobacionCarrito_carritoNull_idempotenciaNoCreaPedido() throws Exception {
        // Guard de idempotencia: si otro webhook ya proceso el carrito, carrito_activo
        // es null y el metodo debe salir sin llamar a PedidoService.save.
        String paymentId = "602";
        String secret = "s";
        String reqId = "r-cart-idem";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(602L, "approved", "approved",
                "CARRITO_uuid-idem", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("602")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-idem");
        cliente.setCarritoActivo(null);
        when(clienteRepository.findByUuidClienteForUpdate("uuid-idem")).thenReturn(Optional.of(cliente));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(pedidoService, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void aplicarAprobacionCarrito_carritoValido_seteaMontoRecibido() throws Exception {
        // Assert complementario al happy path: monto_recibido debe quedar con el precio
        // final del pedido para alinear con el cobro bruto cuando el service lo deja null.
        String paymentId = "610";
        String secret = "s";
        String reqId = "r-cart-monto";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(610L, "approved", "approved",
                "CARRITO_uuid-monto", new BigDecimal("210.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("610")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-monto");
        cliente.setCarritoActivo("{\"tipoPedido\":\"PICK_UP\"}");
        when(clienteRepository.findByUuidClienteForUpdate("uuid-monto")).thenReturn(Optional.of(cliente));

        com.cocinarubi.presentation.dto.request.PedidoRequestDTO dto =
                new com.cocinarubi.presentation.dto.request.PedidoRequestDTO();
        when(carritoCheckoutService.construirDtoDesdeCarrito(eq("uuid-monto"), any())).thenReturn(dto);
        com.cocinarubi.presentation.dto.response.PedidoResponseDTO resp =
                mock(com.cocinarubi.presentation.dto.response.PedidoResponseDTO.class);
        when(resp.getIdPedido()).thenReturn(910);
        when(pedidoService.save(dto)).thenReturn(resp);

        Pedido pedido = new Pedido();
        pedido.setIdPedido(910);
        pedido.setPrecioFinalOrden(new BigDecimal("210.00"));
        when(pedidoRepository.findById(910)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        assertEquals(new BigDecimal("210.00"), pedido.getMontoRecibido(),
                "monto_recibido debe alinearse con precio_final_orden cuando save() no lo setea");
    }

    @Test
    void aplicarAprobacionCarrito_clienteInexistente_registraErrorLogYNoCreaPedido() throws Exception {
        // Pago aprobado sobre un uuid que no corresponde a ningun cliente registrado:
        // dinero cobrado sin pedido ni cliente. Debe quedar en ErrorLog para alerta
        // operacional, y pedidoService.save no se invoca.
        String paymentId = "611";
        String secret = "s";
        String reqId = "r-cart-no-cli";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(611L, "approved", "approved",
                "CARRITO_uuid-fantasma", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("611")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);
        when(clienteRepository.findByUuidClienteForUpdate("uuid-fantasma")).thenReturn(Optional.empty());

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(errorLogService).registrar(eq("/webhook/mercadopago"), eq("POST"),
                any(IllegalStateException.class), isNull());
        verify(pedidoService, never()).save(any());
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    void aplicarAprobacionCarrito_carritoInvalido_registraErrorLogYNoLimpiaCarrito() throws Exception {
        // Fault path cuando CarritoCheckoutService.construirDtoDesdeCarrito lanza
        // (JSON malformado, sin tipoPedido, sin lineas, etc.): ErrorLog + carrito intacto.
        String paymentId = "612";
        String secret = "s";
        String reqId = "r-cart-inv";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(612L, "approved", "approved",
                "CARRITO_uuid-inv", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("612")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-inv");
        cliente.setCarritoActivo("{broken json}");
        when(clienteRepository.findByUuidClienteForUpdate("uuid-inv")).thenReturn(Optional.of(cliente));
        when(carritoCheckoutService.construirDtoDesdeCarrito(eq("uuid-inv"), any()))
                .thenThrow(new com.cocinarubi.domain.service.web.CarritoCheckoutService.CarritoInvalidoException(
                        "Carrito mal formado"));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(errorLogService).registrar(eq("/webhook/mercadopago"), eq("POST"),
                any(com.cocinarubi.domain.service.web.CarritoCheckoutService.CarritoInvalidoException.class),
                isNull());
        verify(pedidoService, never()).save(any());
        assertEquals("{broken json}", cliente.getCarritoActivo(),
                "Carrito permanece intacto para intervencion manual");
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    void aplicarAprobacionCarrito_findByIdPostSaveVacio_registraErrorLogYNoLimpiaCarrito() throws Exception {
        // Estado raro: pedidoService.save devuelve un idPedido pero findById no lo encuentra
        // (borrado concurrente, cache stale). No se puede marcar pagado ni limpiar carrito.
        // Debe registrar en ErrorLog, dejar carrito intacto y no publicar eventos.
        String paymentId = "613";
        String secret = "s";
        String reqId = "r-cart-raro";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(613L, "approved", "approved",
                "CARRITO_uuid-raro", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("613")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-raro");
        cliente.setCarritoActivo("{\"tipoPedido\":\"PICK_UP\"}");
        when(clienteRepository.findByUuidClienteForUpdate("uuid-raro")).thenReturn(Optional.of(cliente));

        com.cocinarubi.presentation.dto.request.PedidoRequestDTO dto =
                new com.cocinarubi.presentation.dto.request.PedidoRequestDTO();
        when(carritoCheckoutService.construirDtoDesdeCarrito(eq("uuid-raro"), any())).thenReturn(dto);
        com.cocinarubi.presentation.dto.response.PedidoResponseDTO resp =
                mock(com.cocinarubi.presentation.dto.response.PedidoResponseDTO.class);
        when(resp.getIdPedido()).thenReturn(999);
        when(pedidoService.save(dto)).thenReturn(resp);
        when(pedidoRepository.findById(999)).thenReturn(Optional.empty());

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(errorLogService).registrar(eq("/webhook/mercadopago"), eq("POST"),
                any(IllegalStateException.class), isNull());
        verify(clienteRepository, never()).save(any(Cliente.class));
        assertNotNull(cliente.getCarritoActivo(),
                "Carrito permanece intacto porque no podemos confirmar el estado real");
        verify(eventPublisher, never()).publishEvent(any(PedidoAutoImpresionJefaEvent.class));
    }

    @Test
    void procesarNotificacion_rejectedCarrito_noTocaCarritoNiPedido() throws Exception {
        // Ancla que un pago rechazado con external_reference=CARRITO_ persiste la
        // transaccion pero NO entra a aplicarAprobacionCarrito. Previene refactors
        // que muevan el guard de STATUS_APPROVED.
        String paymentId = "614";
        String secret = "s";
        String reqId = "r-cart-rej";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(614L, "rejected", "cc_rejected_insufficient_amount",
                "CARRITO_uuid-rej", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("614")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(clienteRepository, never()).findByUuidClienteForUpdate(any());
        verify(pedidoService, never()).save(any());
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    void aplicarAprobacionCarrito_reenvioConPaymentIdDistinto_segundoEsIdempotente() throws Exception {
        // MP puede emitir una segunda preference para el mismo carrito con payment_id
        // distinto. El guard findByPaymentId no filtra el segundo. Pero el guard
        // interno (carrito_activo == null) debe atraparlo sin crear duplicado.
        String paymentId = "615";
        String secret = "s";
        String reqId = "r-cart-reenvio";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(615L, "approved", "approved",
                "CARRITO_uuid-rep", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("615")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        // Cliente ya procesado por un webhook anterior con otro payment_id: carrito en null
        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-rep");
        cliente.setCarritoActivo(null);
        cliente.setCarritoUltimoIdPedido(777L);
        when(clienteRepository.findByUuidClienteForUpdate("uuid-rep")).thenReturn(Optional.of(cliente));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(carritoCheckoutService, never()).construirDtoDesdeCarrito(any(), any());
        verify(pedidoService, never()).save(any());
        assertEquals(777L, cliente.getCarritoUltimoIdPedido(),
                "carrito_ultimo_id_pedido debe preservarse del primer webhook");
    }

    @Test
    void aplicarAprobacionCarrito_pedidoServiceFalla_registraErrorLogYNoLimpiaCarrito() throws Exception {
        // Falla en PedidoService.save (ej. producto desactivado entre checkout y webhook):
        // debe registrarse en ErrorLog y el carrito debe permanecer intacto para
        // intervencion manual. No se puede hacer rollback del pago en MP.
        String paymentId = "603";
        String secret = "s";
        String reqId = "r-cart-fail";
        String sig = firmar(paymentId, reqId, "600", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(603L, "approved", "approved",
                "CARRITO_uuid-fail", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("603")).thenReturn(Optional.empty());
        when(transaccionPersistidor.guardar(any(MercadoPagoTransaccion.class))).thenReturn(true);

        Cliente cliente = new Cliente();
        cliente.setUuidCliente("uuid-fail");
        cliente.setCarritoActivo("{\"tipoPedido\":\"PICK_UP\"}");
        when(clienteRepository.findByUuidClienteForUpdate("uuid-fail")).thenReturn(Optional.of(cliente));

        com.cocinarubi.presentation.dto.request.PedidoRequestDTO dto =
                new com.cocinarubi.presentation.dto.request.PedidoRequestDTO();
        when(carritoCheckoutService.construirDtoDesdeCarrito(eq("uuid-fail"), any())).thenReturn(dto);
        when(pedidoService.save(dto)).thenThrow(new RuntimeException("producto desactivado"));

        service.procesarNotificacion(paymentId, "ts=600,v1=" + sig, reqId);

        verify(errorLogService).registrar(eq("/webhook/mercadopago"), eq("POST"), any(RuntimeException.class), isNull());
        assertNotNull(cliente.getCarritoActivo(),
                "Al fallar save() el carrito_activo DEBE quedar para intervencion manual");
        assertNull(cliente.getCarritoUltimoIdPedido());
        verify(clienteRepository, never()).save(any(Cliente.class));
    }

    @Test
    void procesarNotificacion_carritoPending_persisteTxnSinSideEffects() throws Exception {
        // Para tipo CARRITO en estado pending el service debe persistir la transaccion
        // y retornar sin tocar pedido ni suscripcion (la creacion del Pedido ocurre
        // en Card 136 recien al aprobarse el pago). Este test ancla ese contrato antes
        // de que Card 136 agregue la rama CARRITO aprobada en procesarNotificacion.
        String paymentId = "501";
        String secret = "s";
        String reqId = "r-cart";
        String sig = firmar(paymentId, reqId, "500", secret);
        when(mpProperties.getWebhookSecret()).thenReturn(secret);

        Payment payment = payment(501L, "pending", "pending_waiting_payment",
                "CARRITO_abc-123", new BigDecimal("150.00"));
        doReturn(payment).when(service).findPayment(paymentId);
        when(transaccionRepository.findByPaymentId("501")).thenReturn(Optional.empty());
        ArgumentCaptor<MercadoPagoTransaccion> capTxn = ArgumentCaptor.forClass(MercadoPagoTransaccion.class);
        when(transaccionPersistidor.guardar(capTxn.capture())).thenReturn(true);

        service.procesarNotificacion(paymentId, "ts=500,v1=" + sig, reqId);

        assertEquals(TipoEntidad.CARRITO, capTxn.getValue().getTipoEntidad());
        assertNull(capTxn.getValue().getEntidadId(),
                "entidadId debe ser null para tipo CARRITO (uuid vive en external_reference)");
        assertEquals("CARRITO_abc-123", capTxn.getValue().getExternalReference());
        verify(pedidoRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any(PedidoWebActualizadoEvent.class));
    }

    @Test
    void crearPreferenceCarrito_valido_creaPreferenceConExternalReferenceCarrito() throws Exception {
        Cliente cliente = clienteConUuid("uuid-abc");
        String carrito = "{\"metodoPagoPrincipal\":\"MERCADO_PAGO\",\"precioFinalOrden\":150.00}";

        doReturn(mockPreferenceClient).when(service).newPreferenceClient();
        Preference pref = mock(Preference.class);
        when(pref.getId()).thenReturn("pref-xyz");
        when(pref.getInitPoint()).thenReturn("https://mp/init");
        ArgumentCaptor<PreferenceRequest> capReq = ArgumentCaptor.forClass(PreferenceRequest.class);
        when(mockPreferenceClient.create(capReq.capture())).thenReturn(pref);

        var resp = service.crearPreferenceCarrito(cliente, carrito);

        assertEquals("pref-xyz", resp.getPreferenceId());
        assertEquals("https://mp/init", resp.getInitPoint());
        assertEquals("CARRITO_uuid-abc", capReq.getValue().getExternalReference(),
                "El external_reference debe llevar el prefijo CARRITO_ y el uuidCliente");
        assertEquals(1, capReq.getValue().getItems().size());
        assertEquals(new BigDecimal("150.00"), capReq.getValue().getItems().get(0).getUnitPrice());
    }

    private static Cliente clienteConUuid(String uuid) {
        Cliente c = new Cliente();
        c.setUuidCliente(uuid);
        return c;
    }
}
