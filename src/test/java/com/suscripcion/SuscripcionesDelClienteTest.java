package com.suscripcion;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.OrigenSuscripcion;
import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.domain.service.PedidoSuscripcionService;
import com.cocinarubi.domain.service.SuscripcionSemanalService;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@code GET /web/suscripciones/mias} — el conjunto que el carrito necesita
 * para anticipar el 409 en vez de adivinarlo.
 *
 * <p>Lo que se prueba acá no es "devuelve una lista": es que el conjunto
 * coincida con el que mira la regla de no acumulable. Por eso los casos
 * importantes son la pendiente (que {@code mi-activa} esconde) y los dos
 * paquetes a la vez (que {@code findFirst} recorta).
 */
@ExtendWith(MockitoExtension.class)
public class SuscripcionesDelClienteTest {

    @Mock
    private SuscripcionSemanalRepository suscripcionSemanalRepository;
    @Mock
    private PaqueteTemplateService paqueteTemplateService;
    @Mock
    private ClienteCuentaWebRepository clienteCuentaWebRepository;
    @Mock
    private PedidoSuscripcionService pedidoSuscripcion;

    @InjectMocks
    private SuscripcionSemanalService servicio;

    private static SuscripcionSemanal suscripcion(Integer idPaquete, boolean activo, LocalDate expira) {
        return SuscripcionSemanal.builder()
                .idSuscripcionSemanal(1)
                .identificadorCliente("cliente-1")
                .uuidCliente("uuid-1")
                .semanaInicio(LocalDate.now())
                .comidasPorDia(1)
                .precioSuscripcion(new BigDecimal("750.00"))
                .metodoPago(MetodoPago.EFECTIVO)
                .codigoRecuperacion("ABC123")
                .activo(activo)
                .origen(OrigenSuscripcion.WEB)
                .idPaqueteTemplate(idPaquete)
                .idCuentaClienteWeb(7)
                .fechaInicio(LocalDate.now())
                .fechaExpiracion(expira)
                .duracionSemanas(1)
                .build();
    }

    @Test
    @DisplayName("CA3: la compra pendiente viene en la lista, con activo=false")
    void pendienteAparece() {
        LocalDate expira = LocalDate.now().plusDays(5);
        when(suscripcionSemanalRepository
                .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(7), any()))
                .thenReturn(List.of(suscripcion(1, false, expira)));

        List<SuscripcionSemanalResponseDTO> r = servicio.listarVigentesOPendientes(7, "uuid-1");

        assertEquals(1, r.size());
        assertFalse(r.get(0).isActivo(),
                "La pendiente tiene que llegar marcada como inactiva: es lo que deja al "
                        + "carrito distinguir «pendiente» de «no tiene»");
    }

    @Test
    @DisplayName("CA4: con dos paquetes vigentes vienen los dos, no solo el mas lejano")
    void dosPaquetesVienenLosDos() {
        when(suscripcionSemanalRepository
                .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(7), any()))
                .thenReturn(List.of(
                        suscripcion(2, true, LocalDate.now().plusDays(9)),
                        suscripcion(1, true, LocalDate.now().plusDays(3))));

        List<SuscripcionSemanalResponseDTO> r = servicio.listarVigentesOPendientes(7, "uuid-1");

        assertEquals(2, r.size(), "findFirst se quedaba con uno y el otro era invisible para la pantalla");
        assertEquals(List.of(2, 1), r.stream().map(SuscripcionSemanalResponseDTO::getIdPaqueteTemplate).toList());
    }

    @Test
    @DisplayName("CA2: manda la cuenta web, que es la clave con la que el backend bloquea")
    void prefiereLaCuentaSobreElDispositivo() {
        when(suscripcionSemanalRepository
                .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(7), any()))
                .thenReturn(List.of(suscripcion(1, true, LocalDate.now().plusDays(2))));

        servicio.listarVigentesOPendientes(7, "uuid-de-otro-navegador");

        // Si consultara por uuid, el mismo cliente entrando desde otro dispositivo
        // no veria su suscripcion y la pantalla le ofreceria comprar algo que el
        // servidor rechaza con 409.
        verify(suscripcionSemanalRepository, never())
                .findByUuidClienteAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(any(), any());
    }

    @Test
    @DisplayName("Sin cuenta web cae al dispositivo: el invitado que compro tambien tiene que verlas")
    void sinCuentaUsaElUuid() {
        when(suscripcionSemanalRepository
                .findByUuidClienteAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq("uuid-1"), any()))
                .thenReturn(List.of(suscripcion(1, true, LocalDate.now().plusDays(2))));

        List<SuscripcionSemanalResponseDTO> r = servicio.listarVigentesOPendientes(null, "uuid-1");

        assertEquals(1, r.size());
        verify(suscripcionSemanalRepository, never())
                .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(any(), any());
    }

    @Test
    @DisplayName("Sin cuenta y sin uuid devuelve lista vacia, sin consultar nada")
    void sinIdentidadNoConsulta() {
        assertTrue(servicio.listarVigentesOPendientes(null, "  ").isEmpty());
        verifyNoInteractions(suscripcionSemanalRepository);
    }

    @Test
    @DisplayName("CA1: el DTO trae lo que el carrito necesita para decidir por paquete")
    void elDtoTraeLosCamposQueDecidenElBoton() {
        LocalDate expira = LocalDate.now().plusDays(4);
        when(suscripcionSemanalRepository
                .findByIdCuentaClienteWebAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(7), any()))
                .thenReturn(List.of(suscripcion(3, true, expira)));

        SuscripcionSemanalResponseDTO dto = servicio.listarVigentesOPendientes(7, "uuid-1").get(0);

        assertEquals(3, dto.getIdPaqueteTemplate(), "sin el paquete no se puede evaluar por tarjeta");
        assertTrue(dto.isActivo());
        assertEquals(expira, dto.getFechaExpiracion(), "la fecha decide la ventana de renovacion");
    }
}
