package com.suscripcion;

import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.service.PaqueteTemplateService;
import com.cocinarubi.domain.service.SuscripcionSemanalService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.controller.Web.SuscripcionWebController;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.cocinarubi.presentation.dto.response.SuscripcionSemanalResponseDTO;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@code GET /web/suscripciones/mias} en la capa de presentación.
 *
 * <p>Lo central acá es el CA2: el endpoint no puede aceptar de quién son las
 * subscripciones que devuelve. Si algún día alguien le agrega un parámetro
 * {@code idCuentaClienteWeb} "para que el front lo mande y sea más simple",
 * el último test de esta clase se enciende en rojo: ese parámetro convierte
 * la consulta en un IDOR y deja a cualquiera leer las subscripciones de otro
 * cliente con solo cambiar un número en la URL.
 */
@ExtendWith(MockitoExtension.class)
public class SuscripcionesDelClienteControllerTest {

    @Mock
    private SuscripcionSemanalService suscripcionSemanalService;
    @Mock
    private PaqueteTemplateService paqueteTemplateService;
    @Mock
    private HttpServletRequest request;

    @InjectMocks
    private SuscripcionWebController controller;

    private static Cliente cliente(Integer idCuenta, String uuid) {
        Cliente c = new Cliente();
        c.setIdCuentaClienteWeb(idCuenta);
        c.setUuidCliente(uuid);
        return c;
    }

    @Test
    @DisplayName("Sin sesion responde 401 y no consulta nada")
    void sinSesionEs401() {
        when(request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> controller.mias(request));

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getHttpStatus());
        verifyNoInteractions(suscripcionSemanalService);
    }

    @Test
    @DisplayName("CA2: toma la identidad de la sesion, no de la request")
    void tomaLaIdentidadDeLaSesion() {
        when(request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR))
                .thenReturn(cliente(7, "uuid-1"));
        when(suscripcionSemanalService.listarVigentesOPendientes(eq(7), eq("uuid-1")))
                .thenReturn(List.of());

        controller.mias(request);

        verify(suscripcionSemanalService).listarVigentesOPendientes(7, "uuid-1");
    }

    @Test
    @DisplayName("Sin subscripciones devuelve 200 con lista vacia, no 404 ni null")
    void sinSubscripcionesListaVacia() {
        when(request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR))
                .thenReturn(cliente(7, "uuid-1"));
        when(suscripcionSemanalService.listarVigentesOPendientes(any(), any()))
                .thenReturn(List.of());

        ResponseEntity<ApiResponse<List<SuscripcionSemanalResponseDTO>>> r = controller.mias(request);

        assertEquals(HttpStatus.OK, r.getStatusCode());
        assertNotNull(r.getBody());
        assertNotNull(r.getBody().getData(), "lista vacia, no null: el front itera sin preguntar");
        assertTrue(r.getBody().getData().isEmpty());
    }

    @Test
    @DisplayName("CA1: devuelve la lista completa que arma el servicio")
    void devuelveLaListaCompleta() {
        SuscripcionSemanalResponseDTO a = new SuscripcionSemanalResponseDTO();
        SuscripcionSemanalResponseDTO b = new SuscripcionSemanalResponseDTO();
        when(request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR))
                .thenReturn(cliente(7, "uuid-1"));
        when(suscripcionSemanalService.listarVigentesOPendientes(any(), any()))
                .thenReturn(List.of(a, b));

        ResponseEntity<ApiResponse<List<SuscripcionSemanalResponseDTO>>> r = controller.mias(request);

        assertEquals(2, r.getBody().getData().size(), "el controller no debe recortar la lista");
    }

    @Test
    @DisplayName("CA2 anti-IDOR: el endpoint no acepta identificadores de cliente por parametro")
    void noAceptaIdentificadorPorParametro() throws Exception {
        Method mias = SuscripcionWebController.class.getDeclaredMethod("mias", HttpServletRequest.class);

        assertNotNull(mias.getAnnotation(GetMapping.class), "tiene que seguir siendo un GET");
        assertEquals(1, mias.getParameterCount(),
                "El unico parametro debe ser la request: cualquier otro (idCuentaClienteWeb, "
                        + "uuidCliente, idCliente) convierte esta consulta en un IDOR, porque "
                        + "permitiria leer las subscripciones de otro cliente cambiando la URL");
        assertEquals(HttpServletRequest.class, mias.getParameterTypes()[0]);
        assertArrayEquals(new String[]{"/mias"}, mias.getAnnotation(GetMapping.class).value());
    }
}
