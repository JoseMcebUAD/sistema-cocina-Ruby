package com.cocinarubi.domain.interfaces.web;

import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebRequestDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;
import com.cocinarubi.presentation.dto.web.ResetPasswordWebRequestDTO;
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
     * Solicita recuperación de contraseña (CA5). Genera un token, lo guarda hasheado
     * con expiración 1h y envía el link al correo. Responde sin revelar si existe la cuenta.
     */
    void solicitarRecuperacion(String correo);

    /**
     * Verifica el token de reset, actualiza la contraseña con BCrypt e invalida el token (CA5).
     * Lanza 400 si el token no existe, 422 si está expirado.
     */
    void resetearPassword(ResetPasswordWebRequestDTO dto);

    /**
     * Invalida el token de sesión del cliente web.
     *
     * <p>Idempotente: un token nulo, en blanco o desconocido no hace nada y no es un error.
     *
     * @param tokenPlano el token tal como viaja en la cookie; en BD solo vive su hash
     */
    void logout(String tokenPlano);
}
