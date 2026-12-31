package com.suscripcion;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.cocinarubi.DBConstants.CategoriaProducto;
import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.PaqueteTemplate;
import com.cocinarubi.domain.entity.PaqueteTemplateComida;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.domain.service.SuscripcionSemanalService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.SuscripcionSemanalCompraRequestDTO;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests de HU02 (snapshot inmutable al comprar). No cubre findAll/findById
 * existentes — esos viven en {@link SuscripcionSemanalServiceTest}.
 */
@ExtendWith(MockitoExtension.class)
public class SuscripcionSemanalCompraServiceTest {

    @Mock private SuscripcionSemanalRepository suscripcionSemanalRepository;
    @Mock private PaqueteTemplateService paqueteTemplateService;
    @Mock private ClienteCuentaWebRepository clienteCuentaWebRepository;

    @InjectMocks
    private SuscripcionSemanalService suscripcionSemanalService;

    private PaqueteTemplate template;

    @BeforeEach
    public void setUp() {
        // HU05: en los tests HU02 el cliente existe por defecto; lenient para que
        // los tests HU05 que no llegan a invocarlo no falle por UnnecessaryStubbing.
        lenient().when(clienteCuentaWebRepository.existsById(99)).thenReturn(true);

        template = PaqueteTemplate.builder()
                .idPaqueteTemplate(10)
                .nombre("Paquete familiar L-V")
                .descripcion("5 comidas L-V")
                .precio(new BigDecimal("500.00"))
                .duracionSemanas(1)
                .diasHabilitados("LUN,MAR,MIE,JUE,VIE")
                .comidasPorDia(1)
                .fechaInicioOpcional(java.time.LocalDate.of(2026, 1, 5)) // lunes
                .estatus(Estatus.DISPONIBLE)
                .comidas(new ArrayList<>())
                .build();
        template.addComida(PaqueteTemplateComida.builder()
                .tipoProducto(CategoriaProducto.COMIDA)
                .idProducto(1)
                .cantidad(1)
                .build());
    }

    /**
     * Simula el comportamiento de JPA en save(): asigna id a la entidad y a sus
     * líneas. Sin esto, toResponseDTO() lanza NPE porque el DTO tiene int
     * primitivo para los ids y hace unboxing de Integer null.
     */
    private void stubSaveConId() {
        when(suscripcionSemanalRepository.save(any(SuscripcionSemanal.class))).thenAnswer(inv -> {
            SuscripcionSemanal s = inv.getArgument(0);
            if (s.getIdSuscripcionSemanal() == null) s.setIdSuscripcionSemanal(1);
            s.getComidas().forEach(c -> {
                if (c.getIdSuscripcionSemanalComida() == null) c.setIdSuscripcionSemanalComida(1);
            });
            return s;
        });
    }

    private SuscripcionSemanalCompraRequestDTO dtoCompra() {
        SuscripcionSemanalCompraRequestDTO dto = new SuscripcionSemanalCompraRequestDTO();
        dto.setIdPaqueteTemplate(10);
        dto.setIdCuentaClienteWeb(99);
        dto.setMetodoPago(MetodoPago.TRANSFERENCIA);
        dto.setOrigen(OrigenSuscripcion.WEB);
        return dto;
    }


    // ── CA1: snapshot al comprar ──────────────────────────────────────────────

    @Test
    @DisplayName("comprarPaquete - CA1: snapshot copia precio, duración, días, comidasPorDia y comidas")
    public void comprarPaquete_snapshotCompleto() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(
                Map.of(CategoriaProducto.COMIDA, Map.of(1, "Milanesa")));
        when(suscripcionSemanalRepository.save(any(SuscripcionSemanal.class))).thenAnswer(inv -> {
            SuscripcionSemanal s = inv.getArgument(0);
            s.setIdSuscripcionSemanal(42);
            s.getComidas().forEach(c -> c.setIdSuscripcionSemanalComida(100));
            return s;
        });

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertEquals(42, resp.getIdSuscripcionSemanal());
        assertEquals(10, resp.getIdPaqueteTemplate());
        assertEquals(99, resp.getIdCuentaClienteWeb());
        assertEquals(new BigDecimal("500.00"), resp.getPrecioSuscripcion());
        assertEquals(1, resp.getDuracionSemanas());
        assertEquals("LUN,MAR,MIE,JUE,VIE", resp.getDiasHabilitados());
        assertEquals(1, resp.getComidasPorDia());
        assertEquals(1, resp.getComidas().size());
        assertEquals("Milanesa", resp.getComidas().get(0).getNombreAlMomento());
        // Nace inactiva: la cocina la activa a mano cuando recibe el pago.
        assertFalse(resp.isActivo());
        assertEquals(OrigenSuscripcion.WEB, resp.getOrigen());
        System.out.println("[OK] snapshot completo persistido para id=" + resp.getIdSuscripcionSemanal());
    }

    @Test
    @DisplayName("comprarPaquete - CA1: fechaInicio = primer día habilitado ≥ fechaBase, fechaExpiracion = último día del período")
    public void comprarPaquete_calculoFechas_unaSemana() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        // Template con fechaInicioOpcional = 2026-01-05 (lunes) + días L-V + duración 1 → viernes 2026-01-09
        assertEquals(java.time.LocalDate.of(2026, 1, 5), resp.getFechaInicio());
        assertEquals(java.time.LocalDate.of(2026, 1, 9), resp.getFechaExpiracion());
        System.out.println("[OK] fechas calculadas: inicio=" + resp.getFechaInicio() + ", expira=" + resp.getFechaExpiracion());
    }

    @Test
    @DisplayName("comprarPaquete - CA1: fechaExpiracion para duración = 2 semanas, días L-V (10 días)")
    public void comprarPaquete_calculoFechas_dosSemanas() {
        template.setDuracionSemanas(2);
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        // Lunes 2026-01-05 + 2 semanas L-V (10 días habilitados) → viernes 2026-01-16
        assertEquals(java.time.LocalDate.of(2026, 1, 5), resp.getFechaInicio());
        assertEquals(java.time.LocalDate.of(2026, 1, 16), resp.getFechaExpiracion());
        System.out.println("[OK] multisemana: " + resp.getFechaInicio() + " → " + resp.getFechaExpiracion());
    }

    @Test
    @DisplayName("comprarPaquete - CA1: si fechaBase cae en día no habilitado, desplaza al siguiente")
    public void comprarPaquete_fechaBaseSabado_desplazaALunes() {
        template.setFechaInicioOpcional(java.time.LocalDate.of(2026, 1, 10)); // sábado
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        // Sábado 2026-01-10 con L-V habilitados → inicio salta a lunes 2026-01-12
        assertEquals(java.time.LocalDate.of(2026, 1, 12), resp.getFechaInicio());
        assertEquals(java.time.LocalDate.of(2026, 1, 16), resp.getFechaExpiracion());
        System.out.println("[OK] sábado desplazó a lunes: " + resp.getFechaInicio());
    }

    // ── CA2: edición del template no afecta compras existentes ────────────────

    @Test
    @DisplayName("comprarPaquete - CA2: mutación del template post-compra NO afecta la entidad persistida")
    public void comprarPaquete_mutacionTemplate_noAfectaCompra() {
        ArgumentCaptor<SuscripcionSemanal> captor = ArgumentCaptor.forClass(SuscripcionSemanal.class);
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(
                Map.of(CategoriaProducto.COMIDA, Map.of(1, "Milanesa original")));
        stubSaveConId();

        suscripcionSemanalService.comprarPaquete(dtoCompra());
        verify(suscripcionSemanalRepository).save(captor.capture());
        SuscripcionSemanal persistida = captor.getValue();

        // Snapshot inicial
        assertEquals(new BigDecimal("500.00"), persistida.getPrecioSuscripcion());
        assertEquals("LUN,MAR,MIE,JUE,VIE", persistida.getDiasHabilitados());
        assertEquals("Milanesa original", persistida.getComidas().get(0).getNombreAlMomento());

        // Mutamos el template (como lo haría un admin desde el CRUD)
        template.setPrecio(new BigDecimal("999.99"));
        template.setDiasHabilitados("DOM");
        template.getComidas().get(0).setCantidad(99);

        // La entidad ya persistida no se ve afectada
        assertEquals(new BigDecimal("500.00"), persistida.getPrecioSuscripcion());
        assertEquals("LUN,MAR,MIE,JUE,VIE", persistida.getDiasHabilitados());
        assertEquals("Milanesa original", persistida.getComidas().get(0).getNombreAlMomento());
        assertEquals(1, persistida.getComidas().get(0).getCantidad());
        System.out.println("[OK] mutación del template no afectó la suscripción persistida");
    }

    // ── Validaciones de dominio ───────────────────────────────────────────────

    @Test
    @DisplayName("comprarPaquete - rechaza si el template no está DISPONIBLE")
    public void comprarPaquete_templateNoDisponible() {
        template.setEstatus(Estatus.NO_DISPONIBLE);
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dtoCompra()));
        assertTrue(ex.getMessage().contains("no está disponible"));
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] rechazó compra con estatus NO_DISPONIBLE");
    }

    @Test
    @DisplayName("comprarPaquete - código de recuperación auto-generado de 8 chars")
    public void comprarPaquete_codigoAutogenerado() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertNotNull(resp.getCodigoRecuperacion());
        assertEquals(8, resp.getCodigoRecuperacion().length());
        assertEquals(resp.getCodigoRecuperacion(), resp.getCodigoRecuperacion().toUpperCase());
        System.out.println("[OK] código auto-generado: " + resp.getCodigoRecuperacion());
    }

    @Test
    @DisplayName("comprarPaquete - CA3: response expone todos los campos del snapshot al cliente/admin")
    public void comprarPaquete_responseExponeSnapshot() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(
                Map.of(CategoriaProducto.COMIDA, Map.of(1, "Milanesa")));
        when(suscripcionSemanalRepository.save(any(SuscripcionSemanal.class))).thenAnswer(inv -> {
            SuscripcionSemanal s = inv.getArgument(0);
            s.setIdSuscripcionSemanal(42);
            s.getComidas().forEach(c -> c.setIdSuscripcionSemanalComida(100));
            return s;
        });

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertAll(
                () -> assertNotNull(resp.getFechaInicio(), "fechaInicio"),
                () -> assertNotNull(resp.getFechaExpiracion(), "fechaExpiracion"),
                () -> assertNotNull(resp.getIdPaqueteTemplate(), "idPaqueteTemplate"),
                () -> assertNotNull(resp.getIdCuentaClienteWeb(), "idCuentaClienteWeb"),
                () -> assertNotNull(resp.getDuracionSemanas(), "duracionSemanas"),
                () -> assertNotNull(resp.getDiasHabilitados(), "diasHabilitados"),
                () -> assertFalse(resp.getComidas().isEmpty(), "comidas"),
                () -> assertNotNull(resp.getCodigoRecuperacion(), "codigoRecuperacion")
        );
        System.out.println("[OK] response expone snapshot completo al cliente/admin");
    }

    // ── Rellena identificador automático ──────────────────────────────────────

    @Test
    @DisplayName("comprarPaquete - si no se da identificador, usa 'Cliente web #<id>'")
    public void comprarPaquete_identificadorAutomatico() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalCompraRequestDTO dto = dtoCompra();
        dto.setIdentificadorCliente(null);
        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dto);

        assertEquals("Cliente web #99", resp.getIdentificadorCliente());
        System.out.println("[OK] identificador automático: " + resp.getIdentificadorCliente());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HU05 — Compra restringida a clientes registrados
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("HU05 CA1: rechaza compra WEB cuando idCuentaClienteWeb es null")
    public void comprarPaquete_hu05_sinIdCuentaClienteWeb() {
        SuscripcionSemanalCompraRequestDTO dto = dtoCompra();
        dto.setIdCuentaClienteWeb(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dto));
        assertEquals(ErrorCode.CLIENTE_NO_REGISTRADO, ex.getTipoErrorCode());
        assertTrue(ex.getMessage().contains("iniciar sesión"));
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        verify(paqueteTemplateService, never()).findEntityById(anyInt());
        System.out.println("[OK] HU05 rechazó compra sin idCuentaClienteWeb");
    }

    @Test
    @DisplayName("HU05 CA1: rechaza compra WEB cuando la cuenta no existe en BD")
    public void comprarPaquete_hu05_cuentaInexistente() {
        // Override el stub lenient del @BeforeEach: esta cuenta no existe.
        when(clienteCuentaWebRepository.existsById(99)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dtoCompra()));
        assertEquals(ErrorCode.CLIENTE_NO_REGISTRADO, ex.getTipoErrorCode());
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU05 rechazó compra con cuenta inexistente");
    }

    @Test
    @DisplayName("HU05 CA3: origen=COCINA (admin) NO requiere idCuentaClienteWeb")
    public void comprarPaquete_hu05_cocinaNoRequiereCuenta() {
        SuscripcionSemanalCompraRequestDTO dto = dtoCompra();
        dto.setOrigen(OrigenSuscripcion.COCINA);
        dto.setIdCuentaClienteWeb(null);
        dto.setIdentificadorCliente("Doña Rubí (pago manual)");

        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dto);

        assertEquals(OrigenSuscripcion.COCINA, resp.getOrigen());
        assertNull(resp.getIdCuentaClienteWeb());
        // El check HU05 debe haberse salteado (verify existsById no fue invocado)
        verify(clienteCuentaWebRepository, never()).existsById(anyInt());
        System.out.println("[OK] HU05 permite origen=COCINA sin cuenta web");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HU03 — No acumulable
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("HU03 CA1: rechaza compra si el cliente ya tiene una subscripción activa")
    public void comprarPaquete_hu03_ya_hay_activa() {
        SuscripcionSemanal activa = SuscripcionSemanal.builder()
                .idSuscripcionSemanal(77)
                .idCuentaClienteWeb(99)
                .activo(true)
                .fechaExpiracion(java.time.LocalDate.of(2099, 12, 31))
                .build();
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(suscripcionSemanalRepository
                .findFirstByIdCuentaClienteWebAndIdPaqueteTemplateAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(99), eq(10), any(java.time.LocalDate.class)))
                .thenReturn(java.util.Optional.of(activa));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dtoCompra()));

        assertEquals(ErrorCode.SUBSCRIPCION_YA_ACTIVA, ex.getTipoErrorCode());
        assertTrue(ex.getMessage().contains("2099-12-31"),
                "El mensaje debe incluir la fecha de expiración: " + ex.getMessage());
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 rechazó compra con subscripción activa hasta " + activa.getFechaExpiracion());
    }

    @Test
    @DisplayName("HU03 CA2: permite compra cuando la anterior ya expiró (Optional.empty)")
    public void comprarPaquete_hu03_anterior_expirada() {
        // Default del mock devuelve Optional.empty → sin activa.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertNotNull(resp);
        assertEquals(99, resp.getIdCuentaClienteWeb());
        verify(suscripcionSemanalRepository).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 permitió compra sin activa previa");
    }

    @Test
    @DisplayName("HU03: no valida acumulación si no hay idCuentaClienteWeb (ej. COCINA con identificador libre)")
    public void comprarPaquete_hu03_sin_cuenta_no_valida() {
        SuscripcionSemanalCompraRequestDTO dto = dtoCompra();
        dto.setOrigen(OrigenSuscripcion.COCINA);
        dto.setIdCuentaClienteWeb(null);
        dto.setIdentificadorCliente("Walkin manual");

        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        suscripcionSemanalService.comprarPaquete(dto);

        // El query de HU03 NO se invoca cuando no hay cuenta.
        verify(suscripcionSemanalRepository, never())
                .findFirstByIdCuentaClienteWebAndIdPaqueteTemplateAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        any(), any(), any());
        System.out.println("[OK] HU03 no se ejecuta sin idCuentaClienteWeb");
    }

    // ── Activación manual (CARD-146) ─────────────────────────────────────────

    @Test
    @DisplayName("comprarPaquete - la subscripción nace INACTIVA: la activa la cocina a mano")
    public void comprarPaquete_naceInactiva() {
        // Regresion: comprarPaquete ponia .activo(true) sin mirar el metodo de pago,
        // asi que cualquiera quedaba con una suscripcion utilizable sin haber pagado.
        // El cobro se acuerda por WhatsApp y la cocina la enciende desde el panel.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(
                Map.of(CategoriaProducto.COMIDA, Map.of(1, "Milanesa")));
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertFalse(resp.isActivo(), "no debe activarse sola al comprar");

        // Se comprueba sobre la entidad guardada y no solo sobre el DTO: lo que
        // importa es lo que queda en la base, que es contra lo que consultan
        // /mi-activa y la validacion de no acumulable.
        ArgumentCaptor<SuscripcionSemanal> captor = ArgumentCaptor.forClass(SuscripcionSemanal.class);
        verify(suscripcionSemanalRepository).save(captor.capture());
        assertFalse(captor.getValue().isActivo(), "la fila persistida debe nacer inactiva");

        System.out.println("[OK] la compra deja la suscripcion inactiva, pendiente de la cocina");
    }

    // ── HU03 por paquete y ventana de renovacion (CARD-147) ──────────────────

    /** Deja al repositorio devolviendo `vigente` para el paquete 10 del cliente 99. */
    private void stubVigenteDelMismoPaquete(SuscripcionSemanal vigente) {
        when(suscripcionSemanalRepository
                .findFirstByIdCuentaClienteWebAndIdPaqueteTemplateAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(99), eq(10), any(java.time.LocalDate.class)))
                .thenReturn(java.util.Optional.of(vigente));
    }

    private SuscripcionSemanal vigente(boolean activo, java.time.LocalDate expiracion) {
        return SuscripcionSemanal.builder()
                .idSuscripcionSemanal(77)
                .idCuentaClienteWeb(99)
                .idPaqueteTemplate(10)
                .activo(activo)
                .fechaExpiracion(expiracion)
                .build();
    }

    @Test
    @DisplayName("HU03: una compra PENDIENTE del mismo paquete bloquea otra igual")
    public void comprarPaquete_hu03_pendiente_bloquea() {
        // Desde CARD-146 la compra nace inactiva. Si la regla solo mirara activo=true,
        // el cliente podria comprar el mismo paquete muchas veces mientras la cocina
        // todavia no confirmo el pago de la primera.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        stubVigenteDelMismoPaquete(vigente(false, java.time.LocalDate.of(2099, 12, 31)));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dtoCompra()));

        assertEquals(ErrorCode.SUBSCRIPCION_YA_ACTIVA, ex.getTipoErrorCode());
        assertTrue(ex.getMessage().contains("pendiente"),
                "debe explicar que esta pendiente de la cocina: " + ex.getMessage());
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 bloqueo la compra con una pendiente del mismo paquete");
    }

    @Test
    @DisplayName("HU03: tener un paquete no impide comprar OTRO distinto")
    public void comprarPaquete_hu03_otroPaquete_sePermite() {
        // La regla es por paquete. El repositorio filtra por template, asi que para
        // uno distinto no hay vigente y la compra pasa: ese es justamente el caso
        // que la version anterior bloqueaba de mas, porque consultaba por cliente.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertNotNull(resp);
        verify(suscripcionSemanalRepository).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 permitio comprar un paquete distinto");
    }

    @Test
    @DisplayName("HU03: la renovacion se habilita cuando a la activa le queda un dia")
    public void comprarPaquete_hu03_ventanaRenovacion_permite() {
        // Vence manana: entra en la ventana, para que el cliente pueda encadenar sin
        // quedarse un dia sin servicio esperando a que caduque.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubVigenteDelMismoPaquete(
                vigente(true, java.time.LocalDate.now(Constants.ZONA_MERIDA).plusDays(1)));
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertNotNull(resp);
        verify(suscripcionSemanalRepository).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 dejo renovar a un dia del vencimiento");
    }

    @Test
    @DisplayName("HU03: vencer hoy tambien habilita la renovacion")
    public void comprarPaquete_hu03_venceHoy_permite() {
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubVigenteDelMismoPaquete(
                vigente(true, java.time.LocalDate.now(Constants.ZONA_MERIDA)));
        stubSaveConId();

        assertNotNull(suscripcionSemanalService.comprarPaquete(dtoCompra()));
        System.out.println("[OK] HU03 dejo renovar el mismo dia del vencimiento");
    }

    @Test
    @DisplayName("HU03: a dos dias del vencimiento todavia NO se puede renovar")
    public void comprarPaquete_hu03_dosDias_bloquea() {
        // Limite exacto de la ventana: con dos dias por delante sigue bloqueada.
        // Es el borde que separa este caso del de arriba.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        java.time.LocalDate expira = java.time.LocalDate.now(Constants.ZONA_MERIDA).plusDays(2);
        stubVigenteDelMismoPaquete(vigente(true, expira));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> suscripcionSemanalService.comprarPaquete(dtoCompra()));

        assertEquals(ErrorCode.SUBSCRIPCION_YA_ACTIVA, ex.getTipoErrorCode());
        assertTrue(ex.getMessage().contains(expira.toString()),
                "debe decir hasta cuando vale: " + ex.getMessage());
        verify(suscripcionSemanalRepository, never()).save(any(SuscripcionSemanal.class));
        System.out.println("[OK] HU03 bloqueo la renovacion anticipada a dos dias");
    }

    // ── Estado explicito (CARD-149) ──────────────────────────────────────────

    @Test
    @DisplayName("comprarPaquete - nace en PENDIENTE_PAGO, no solo con el flag apagado")
    public void comprarPaquete_naceEnPendienteDePago() {
        // El flag por si solo no distingue «esperando que la cocina confirme» de
        // «apagada»: eso es lo que el estado agrega, y lo que el perfil del cliente
        // necesita para explicar por que todavia no puede usarla.
        when(paqueteTemplateService.findEntityById(10)).thenReturn(template);
        when(paqueteTemplateService.resolverNombresPara(anyList())).thenReturn(Map.of());
        stubSaveConId();

        SuscripcionSemanalResponseDTO resp = suscripcionSemanalService.comprarPaquete(dtoCompra());

        assertEquals(EstadoSuscripcion.PENDIENTE_PAGO, resp.getEstado());

        ArgumentCaptor<SuscripcionSemanal> captor = ArgumentCaptor.forClass(SuscripcionSemanal.class);
        verify(suscripcionSemanalRepository).save(captor.capture());
        SuscripcionSemanal guardada = captor.getValue();
        assertEquals(EstadoSuscripcion.PENDIENTE_PAGO, guardada.getEstado());
        // Las dos columnas tienen que contar lo mismo.
        assertFalse(guardada.isActivo(), "el flag debe acompaniar al estado");

        System.out.println("[OK] la compra nace en PENDIENTE_PAGO");
    }

    @Test
    @DisplayName("marcarActiva / marcarPendienteDePago dejan flag y estado en sintonia")
    public void helpersDeEstado_mantienenAmbasColumnas() {
        // El riesgo real de tener dos columnas que dicen lo mismo es que se separen.
        // Los helpers existen para que nadie toque una sin la otra.
        SuscripcionSemanal s = SuscripcionSemanal.builder().build();

        s.marcarActiva();
        assertEquals(EstadoSuscripcion.ACTIVA, s.getEstado());
        assertTrue(s.isActivo());

        s.marcarPendienteDePago();
        assertEquals(EstadoSuscripcion.PENDIENTE_PAGO, s.getEstado());
        assertFalse(s.isActivo());

        // Apagar una activa la devuelve a pendiente: con dos estados no hay «cancelada».
        s.sincronizarEstadoDesdeActivo(true);
        assertEquals(EstadoSuscripcion.ACTIVA, s.getEstado());
        s.sincronizarEstadoDesdeActivo(false);
        assertEquals(EstadoSuscripcion.PENDIENTE_PAGO, s.getEstado());
        assertFalse(s.isActivo());

        System.out.println("[OK] flag y estado no se separan");
    }
}
