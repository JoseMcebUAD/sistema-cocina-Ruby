package com.carritocheckout;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.domain.service.web.CarritoCheckoutService;
import com.cocinarubi.domain.service.web.CarritoCheckoutService.CarritoInvalidoException;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarritoCheckoutServiceTest {

    private CarritoCheckoutService service;

    @BeforeEach
    void setUp() {
        service = new CarritoCheckoutService(new ObjectMapper());
    }

    @Test
    void construir_jsonValido_fuerzaUuidMetodoMPYSaltarConfirmacion() {
        String carrito = """
                {
                  "tipoPedido": "DOMICILIO",
                  "uuidCliente": "uuid-del-json-que-se-ignora",
                  "metodoPagoPrincipal": "EFECTIVO",
                  "pedidoCreadoDesde": "COCINA",
                  "saltarConfirmacion": false,
                  "productosCocina": [
                    { "idProductoCocina": 7, "cantidad": 1 }
                  ]
                }
                """;

        PedidoRequestDTO dto = service.construirDtoDesdeCarrito("uuid-autoritativo", carrito);

        assertEquals("uuid-autoritativo", dto.getUuidCliente(),
                "El uuid del parametro debe sobrescribir el del JSON (anti-suplantacion)");
        assertEquals(MetodoPago.MERCADO_PAGO, dto.getMetodoPagoPrincipal(),
                "El metodo se fuerza a MERCADO_PAGO: a esta altura el webhook de MP ya confirmo el pago");
        assertEquals(PedidoCreadoDesde.WEB, dto.getPedidoCreadoDesde(),
                "El canal se fuerza a WEB: el carrito viene del cliente web");
        assertTrue(dto.isSaltarConfirmacion(),
                "saltarConfirmacion=true: pago ya aprobado, sin ventana de prorroga");
        assertEquals(TipoPedido.DOMICILIO, dto.getTipoPedido(),
                "tipoPedido se preserva del JSON");
    }

    @Test
    void construir_jsonNulo_lanzaCarritoInvalido() {
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", null));
    }

    @Test
    void construir_jsonBlanco_lanzaCarritoInvalido() {
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", "   "));
    }

    @Test
    void construir_jsonMalFormado_lanzaCarritoInvalido() {
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", "{no-json"));
    }

    @Test
    void construir_sinTipoPedido_lanzaCarritoInvalido() {
        String carrito = """
                {
                  "productosCocina": [ { "idProductoCocina": 7, "cantidad": 1 } ]
                }
                """;
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", carrito));
    }

    @Test
    void construir_sinLineas_lanzaCarritoInvalido() {
        String carrito = """
                {
                  "tipoPedido": "PICK_UP",
                  "comidas": [], "desayunos": [], "basicos": [], "productosCocina": []
                }
                """;
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", carrito));
    }

    @Test
    void construir_tipoPedidoInvalidoEnEnum_lanzaCarritoInvalido() {
        // Diferencia con sinTipoPedido: aqui el campo esta presente pero no coincide
        // con ningun valor del enum TipoPedido. Jackson lanza InvalidFormatException,
        // que el service convierte en CarritoInvalidoException via el catch general.
        String carrito = """
                {
                  "tipoPedido": "VOLADO",
                  "productosCocina": [ { "idProductoCocina": 7, "cantidad": 1 } ]
                }
                """;
        assertThrows(CarritoInvalidoException.class,
                () -> service.construirDtoDesdeCarrito("uuid-x", carrito));
    }
}
