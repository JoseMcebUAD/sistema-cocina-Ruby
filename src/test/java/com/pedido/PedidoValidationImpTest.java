package com.pedido;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.dao.BasicoRepository;
import com.cocinarubi.dao.ComboRepository;
import com.cocinarubi.dao.ComidaRepository;
import com.cocinarubi.dao.ComplementoRepository;
import com.cocinarubi.dao.DesayunoRepository;
import com.cocinarubi.dao.OfertaRepository;
import com.cocinarubi.dao.ProductoCocinaRepository;
import com.cocinarubi.dao.RegistroClienteRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.strategy.strategyImplementation.PedidoValidationImp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests unitarios de {@link PedidoValidationImp#validarMetodosPagoPermitidosWeb}.
 * Capa: unit test — invoca el método privado por reflexión para no alterar la visibilidad en producción.
 */
@ExtendWith(MockitoExtension.class)
class PedidoValidationImpTest {

    @Mock private ComidaRepository comidaRepository;
    @Mock private DesayunoRepository desayunoRepository;
    @Mock private BasicoRepository basicoRepository;
    @Mock private ProductoCocinaRepository productoCocinaRepository;
    @Mock private ComplementoRepository complementoRepository;
    @Mock private RutaRepository rutaRepository;
    @Mock private RegistroClienteRepository registroClienteRepository;
    @Mock private ComboRepository comboRepository;
    @Mock private OfertaRepository ofertaRepository;

    private PedidoValidationImp validator;
    private Method validarMetodosPagoPermitidosWeb;

    @BeforeEach
    void setUp() throws NoSuchMethodException {
        validator = new PedidoValidationImp(
                comidaRepository, desayunoRepository, basicoRepository,
                productoCocinaRepository, complementoRepository, rutaRepository,
                registroClienteRepository, comboRepository, ofertaRepository);

        // Reflection: el helper es private en producción; lo invocamos directamente para evitar
        // armar un DTO que pase todas las demás validaciones del pipeline paralelo de validarPost().
        validarMetodosPagoPermitidosWeb = PedidoValidationImp.class.getDeclaredMethod(
                "validarMetodosPagoPermitidosWeb", PedidoRequestDTO.class);
        validarMetodosPagoPermitidosWeb.setAccessible(true);
    }

    @Test
    @DisplayName("WEB con TARJETA principal: pasa")
    void web_tarjeta_pasa() {
        PedidoRequestDTO dto = dtoWeb(MetodoPago.TARJETA, null);
        assertDoesNotThrow(() -> invocar(dto));
    }

    @Test
    @DisplayName("WEB con EFECTIVO principal: pasa")
    void web_efectivo_pasa() {
        PedidoRequestDTO dto = dtoWeb(MetodoPago.EFECTIVO, null);
        assertDoesNotThrow(() -> invocar(dto));
    }

    @Test
    @DisplayName("WEB con TRANSFERENCIA principal: lanza BusinessException 400 VALIDACION")
    void web_transferencia_principal_lanza() {
        PedidoRequestDTO dto = dtoWeb(MetodoPago.TRANSFERENCIA, null);
        BusinessException be = capturarBusinessException(dto);
        assertEquals(HttpStatus.BAD_REQUEST, be.getHttpStatus());
        assertEquals(ErrorCode.VALIDACION, be.getTipoErrorCode());
        assertTrue(be.getMessage().contains("TRANSFERENCIA"));
        assertTrue(be.getMessage().contains("carrito del link"));
    }

    @Test
    @DisplayName("WEB con TARJETA principal y TRANSFERENCIA secundario: lanza BusinessException")
    void web_secundario_transferencia_lanza() {
        PedidoRequestDTO dto = dtoWeb(MetodoPago.TARJETA, MetodoPago.TRANSFERENCIA);
        BusinessException be = capturarBusinessException(dto);
        assertEquals(HttpStatus.BAD_REQUEST, be.getHttpStatus());
        assertEquals(ErrorCode.VALIDACION, be.getTipoErrorCode());
        assertTrue(be.getMessage().contains("secundario"));
    }

    @Test
    @DisplayName("COCINA con TRANSFERENCIA principal: pasa (canal interno sin restricción)")
    void cocina_transferencia_pasa() {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.COCINA);
        dto.setMetodoPagoPrincipal(MetodoPago.TRANSFERENCIA);
        assertDoesNotThrow(() -> invocar(dto));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private PedidoRequestDTO dtoWeb(MetodoPago principal, MetodoPago secundario) {
        PedidoRequestDTO dto = new PedidoRequestDTO();
        dto.setPedidoCreadoDesde(PedidoCreadoDesde.WEB);
        dto.setMetodoPagoPrincipal(principal);
        dto.setMetodoPagoSecundario(secundario);
        return dto;
    }

    private void invocar(PedidoRequestDTO dto) throws Exception {
        try {
            validarMetodosPagoPermitidosWeb.invoke(validator, dto);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw e;
        }
    }

    private BusinessException capturarBusinessException(PedidoRequestDTO dto) {
        return assertThrows(BusinessException.class, () -> invocar(dto));
    }
}
