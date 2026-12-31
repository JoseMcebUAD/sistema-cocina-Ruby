package com.cocinarubi.domain.interfaces.web;

import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebRequestDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface IClienteWebService {

    SesionWebResult sesion(ClienteWebRequestDTO dto);

    /**
     * Crea una cuenta web con correo y contraseña, y asocia los pedidos previos del
     * dispositivo a la nueva cuenta.
     */
    RegistroWebResponseDTO registrar(RegistroWebRequestDTO dto);

    List<RutaWebResponseDTO> rutas();

    List<RutaWebResponseDTO> rutasPorUbicacion(double lat, double lng);

    /** Historial paginado de pedidos para un cliente invitado (sin cuenta). */
    Page<PedidoResponseDTO> ultimosPedidos(String uuidCliente, Pageable pageable);

    /**
     * Historial combinado paginado para un cliente con cuenta: incluye pedidos del
     * dispositivo actual y de todos los dispositivos previos cuya cuenta fue reclamada.
     */
    Page<PedidoResponseDTO> ultimosPedidosCuenta(String uuidCliente, Integer idUsuarioWeb, Pageable pageable);

    /**
     * Publica {@link com.cocinarubi.event.web.AsociarPedidosEvent} para que los pedidos
     * del dispositivo queden asociados a la cuenta web tras el commit del registro o login.
     */
    void asociarPedidosAlRegistrarse(String uuidCliente, Integer idUsuarioWeb);

    /**
     * Autentica al cliente con correo y contraseña. Renueva el session_token del dispositivo
     * y publica AsociarPedidosEvent si se recibe uuidCliente.
     * El token plano viaja solo por cookie HttpOnly; nunca en el body.
     */
    LoginWebResult login(LoginWebRequestDTO dto, String uuidCliente);

    /**
     * Solicita recuperación de contraseña. Responde sin revelar si el correo existe (CA5).
     * El envío real de email es un stub hasta que se configure la infraestructura de mail.
     */
    void solicitarRecuperacion(String correo);

    /**
     * Invalida el token de sesión del cliente web.
     *
     * <p>Idempotente: un token nulo, en blanco o desconocido no hace nada y no es un error.
     *
     * @param tokenPlano el token tal como viaja en la cookie; en BD solo vive su hash
     */
    void logout(String tokenPlano);

    /**
     * Guarda el carrito del cliente web antes del checkout con Mercado Pago (MP Fase 3).
     * El JSON se almacena como blob opaco en {@code cliente.carrito_activo}; el backend
     * no lo valida ni lo parsea aquí — eso lo hace el webhook al crear el Pedido.
     */
    void guardarCarrito(String uuidCliente, String carritoJson);

    /**
     * Recupera el carrito guardado del cliente web; devuelve {@code null} si no hay
     * ningún checkout MP en vuelo.
     */
    String obtenerCarrito(String uuidCliente);

    /**
     * Elimina el carrito guardado del cliente web. Usado por el webhook de MP tras
     * crear el Pedido, y por el abandono explícito del checkout.
     */
    void eliminarCarrito(String uuidCliente);

    /**
     * Devuelve el estado del checkout del cliente para polling post-pago MP
     * (Card 137). Siempre responde 200: "pendiente" si hay carrito sin pedido,
     * "creado" + idPedido si el webhook ya creo el Pedido, "expirado" si no hay
     * carrito ni pedido asociado.
     */
    com.cocinarubi.presentation.dto.web.CheckoutEstadoResponseDTO consultarEstadoCarrito(String uuidCliente);
}
