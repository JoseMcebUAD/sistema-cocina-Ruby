package com.cocinarubi.presentation.controller.Web;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.interfaces.IMenuWebService;
import com.cocinarubi.domain.interfaces.web.IClienteWebService;
import com.cocinarubi.domain.interfaces.web.LoginWebResult;
import com.cocinarubi.domain.interfaces.web.SesionWebResult;
import com.cocinarubi.domain.service.CodigoClienteService;
import com.cocinarubi.domain.service.MercadoPagoService;
import com.cocinarubi.domain.service.OfertaPreviewService;
import com.cocinarubi.domain.service.web.PedidoWebService;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.request.MercadoPagoPreferenceRequestDTO;
import com.cocinarubi.presentation.dto.request.OfertaPreviewRequestDTO;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.response.ApiResponse;
import com.cocinarubi.presentation.dto.response.CodigoClienteResponseDTO;
import com.cocinarubi.presentation.dto.response.MercadoPagoPreferenceResponseDTO;
import com.cocinarubi.presentation.dto.response.OfertaMenuDTO;
import com.cocinarubi.presentation.dto.response.OfertaPreviewResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.CarritoGuardadoResponseDTO;
import com.cocinarubi.presentation.dto.web.CarritoWebRequestDTO;
import com.cocinarubi.presentation.dto.web.CarritoWebResponseDTO;
import com.cocinarubi.presentation.dto.web.CheckoutEstadoResponseDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebRequestDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebResponseDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/web")
@Validated
@Tag(name = "Web - Clientes", description = "Endpoints públicos para la app web de clientes")
public class ClienteWebController {

    private final IClienteWebService clienteWebService;
    private final PedidoWebService pedidoWebService;
    private final CodigoClienteService codigoClienteService;
    private final OfertaPreviewService ofertaPreviewService;
    private final IMenuWebService menuWebService;
    private final MercadoPagoService mercadoPagoService;
    private final PedidoRepository pedidoRepository;

    public ClienteWebController(IClienteWebService clienteWebService,
                                PedidoWebService pedidoWebService,
                                CodigoClienteService codigoClienteService,
                                OfertaPreviewService ofertaPreviewService,
                                IMenuWebService menuWebService,
                                MercadoPagoService mercadoPagoService,
                                PedidoRepository pedidoRepository) {
        this.clienteWebService = clienteWebService;
        this.pedidoWebService = pedidoWebService;
        this.codigoClienteService = codigoClienteService;
        this.ofertaPreviewService = ofertaPreviewService;
        this.menuWebService = menuWebService;
        this.mercadoPagoService = mercadoPagoService;
        this.pedidoRepository = pedidoRepository;
    }

    // Inicia o recupera la sesión del cliente; prioriza la cookie existente sobre el UUID del body y la genera si no hay ninguno
    @PostMapping("/sesion")
    public ResponseEntity<ApiResponse<ClienteWebResponseDTO>> sesion(
            @Valid @RequestBody ClienteWebRequestDTO dto,
            HttpServletRequest request,
            HttpServletResponse response) {

        String uuid = resolverUuid(request, dto.getUuidCliente());
        dto.setUuidCliente(uuid);

        // Cookie de identidad del navegador (persistente 1 año, no es un secreto)
        ResponseCookie cookieUuid = ResponseCookie.from("uuid_cliente", uuid)
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ofDays(365))
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieUuid.toString());

        SesionWebResult resultado = clienteWebService.sesion(dto);
        // Solo emitimos la cookie de sesion cuando el service genera un token nuevo (renovacion o alta).
        // El token vive solo en la cookie HttpOnly; nunca en el body ni en logs.
        if (resultado.tokenPlano() != null) {
            ResponseCookie cookieToken = ResponseCookie.from("session_token", resultado.tokenPlano())
                    .httpOnly(true)
                    .secure(true)
                    .sameSite("None")
                    .maxAge(Duration.ofDays(7))
                    .path("/")
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookieToken.toString());
        }

        return ResponseEntity.ok(ApiResponse.exito(200, "Sesión iniciada correctamente",
                resultado.dto()));
    }

    private String resolverUuid(HttpServletRequest request, String uuidDelBody) {
        if (request.getCookies() != null) {
            String desdeCookie = Arrays.stream(request.getCookies())
                    .filter(c -> "uuid_cliente".equals(c.getName()))
                    .map(Cookie::getValue)
                    .findFirst()
                    .orElse(null);
            if (desdeCookie != null && !desdeCookie.isBlank()) return desdeCookie;
        }
        if (uuidDelBody != null && !uuidDelBody.isBlank()) return uuidDelBody;
        return UUID.randomUUID().toString();
    }

    // Devuelve la lista de rutas de entrega disponibles
    @GetMapping("/rutas")
    public ResponseEntity<ApiResponse<List<RutaWebResponseDTO>>> rutas() {
        return ResponseEntity.ok(ApiResponse.exito(200, "Rutas obtenidas correctamente",
                clienteWebService.rutas()));
    }

    // Detecta las rutas cuyo polígono contiene la ubicación dada; devuelve lista para que el cliente elija si hay solapamiento
    @GetMapping("/rutas/por-ubicacion")
    public ResponseEntity<ApiResponse<List<RutaWebResponseDTO>>> rutasPorUbicacion(
            @RequestParam double lat,
            @RequestParam double lng) {
        List<RutaWebResponseDTO> rutas = clienteWebService.rutasPorUbicacion(lat, lng);
        if (rutas.isEmpty()) {
            throw new BusinessException(
                    "La ubicación no pertenece a ninguna zona de reparto", HttpStatus.NOT_FOUND);
        }
        String mensaje = rutas.size() == 1
                ? "Ruta encontrada"
                : "La ubicación pertenece a " + rutas.size() + " zonas, el cliente debe elegir";
        return ResponseEntity.ok(ApiResponse.exito(200, mensaje, rutas));
    }

    // Retorna el historial paginado del cliente. Si el dispositivo tiene cuenta vinculada,
    // ClienteWebService devuelve el historial combinado de todos sus dispositivos.
    @Operation(
            summary = "Historial paginado de pedidos del cliente",
            description = "Parametros: page (default 0, min 0), size (default 10, min 1, max 100). Orden: fecha de expedicion descendente."
    )
    @GetMapping("/pedidos")
    public ResponseEntity<ApiResponse<Page<PedidoResponseDTO>>> ultimosPedidos(
            HttpServletRequest request,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size) {
        // ClienteSessionFilter: valida el session token y expone el Cliente autenticado
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        return ResponseEntity.ok(ApiResponse.exito(200, "Pedidos obtenidos correctamente",
                clienteWebService.ultimosPedidos(autenticado.getUuidCliente(), PageRequest.of(page, size))));
    }

    // Consulta el estatus y la tarifa de un código de cliente especial
    @GetMapping("/codigo-cliente/{codigo}")
    public ResponseEntity<ApiResponse<CodigoClienteResponseDTO>> consultarCodigoCliente(
            @PathVariable String codigo) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Código de cliente encontrado",
                codigoClienteService.findByCodigoCliente(codigo)));
    }

    // Registra un nuevo pedido y retorna 201 con el recurso creado
    @PostMapping("/pedidos")
    public ResponseEntity<ApiResponse<PedidoResponseDTO>> crearPedido(
            @Valid @RequestBody PedidoRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Pedido creado correctamente",
                        pedidoWebService.save(dto)));
    }

    // Detalle de un pedido del cliente autenticado; usado para el polling de pago MercadoPago
    @GetMapping("/pedidos/{id}")
    public ResponseEntity<ApiResponse<PedidoResponseDTO>> getPedido(
            @PathVariable int id,
            HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        return ResponseEntity.ok(ApiResponse.exito(200, "Pedido obtenido correctamente",
                pedidoWebService.findByIdParaCliente(id, autenticado.getUuidCliente())));
    }

    // Actualiza los datos de un pedido existente identificado por su ID
    @PutMapping("/pedidos/{id}")
    public ResponseEntity<ApiResponse<PedidoResponseDTO>> actualizarPedido(
            @PathVariable int id,
            @Valid @RequestBody PedidoRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Pedido actualizado correctamente",
                pedidoWebService.update(id, dto)));
    }

    // Elimina un pedido propio del cliente dentro de la ventana de 3 min (HU35).
    // Errores: 404 (no existe o pedido ajeno, CA5), 409 (ventana cerrada o MP pagado, CA2/CA4),
    // 429 (rate limit, CA7). Sin body de respuesta: 204 No Content.
    @DeleteMapping("/pedidos/{id}")
    public ResponseEntity<Void> eliminarPedido(
            @PathVariable int id,
            HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (autenticado == null) {
            throw new BusinessException("Sesion web requerida", HttpStatus.UNAUTHORIZED);
        }
        pedidoWebService.eliminar(id, autenticado.getUuidCliente());
        return ResponseEntity.noContent().build();
    }

    // Crea una preference de MercadoPago para un pedido del cliente autenticado.
    // El monto se calcula server-side desde pedido.precioFinalOrden; el front
    // no envia monto. Errores: 403 (pedido ajeno), 404 (no existe), 409 (ya pagado),
    // 422 (metodo de pago distinto a MERCADO_PAGO).
    @PostMapping("/pagos/mercadopago/preference")
    public ResponseEntity<ApiResponse<MercadoPagoPreferenceResponseDTO>> crearPreferenceMP(
            @Valid @RequestBody MercadoPagoPreferenceRequestDTO dto,
            HttpServletRequest request) {

        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        if (autenticado == null) {
            throw new BusinessException("Sesion web requerida", HttpStatus.UNAUTHORIZED);
        }

        Pedido pedido = pedidoRepository.findById(dto.getPedidoId())
                .orElseThrow(() -> new BusinessException("Pedido no encontrado", HttpStatus.NOT_FOUND));

        if (!autenticado.getUuidCliente().equals(pedido.getUuidCliente())) {
            throw new BusinessException(
                    "No tienes permiso para iniciar el pago de este pedido", HttpStatus.FORBIDDEN);
        }
        if (pedido.isPagado()) {
            throw new BusinessException("Este pedido ya fue pagado", HttpStatus.CONFLICT);
        }
        if (pedido.getMetodoPagoPrincipal() != MetodoPago.MERCADO_PAGO) {
            throw new BusinessException(
                    "El pedido no esta configurado para pagarse con MercadoPago",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }

        MercadoPagoPreferenceResponseDTO preference = mercadoPagoService.crearPreferencePedido(pedido);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Preference creada", preference));
    }

    // Retorna las ofertas activas disponibles. `tipoPedido` es opcional: sin
    // informar se devuelven todas para que el frontend las muestre antes de que
    // el cliente elija modalidad y valide la restricción al momento de pagar.
    @GetMapping("/ofertas")
    public ResponseEntity<ApiResponse<List<OfertaMenuDTO>>> ofertas(
            @RequestParam(required = false) TipoPedido tipoPedido) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Ofertas obtenidas correctamente",
                menuWebService.getOfertasParaWeb(tipoPedido)));
    }

    // Registra una cuenta web con correo y contraseña; devuelve 201 con los datos públicos de la cuenta
    @PostMapping("/cuenta/registro")
    public ResponseEntity<ApiResponse<RegistroWebResponseDTO>> registro(
            @Valid @RequestBody RegistroWebRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Cuenta creada correctamente",
                        clienteWebService.registrar(dto)));
    }

    // Autentica al cliente con correo y contraseña; emite session_token y vincula pedidos previos del dispositivo
    @PostMapping("/cuenta/login")
    public ResponseEntity<ApiResponse<RegistroWebResponseDTO>> login(
            @Valid @RequestBody LoginWebRequestDTO dto,
            HttpServletRequest request,
            HttpServletResponse response) {

        String uuid = resolverUuid(request, dto.getUuidCliente());

        // Emite cookie de identidad del dispositivo (persistente 1 año)
        ResponseCookie cookieUuid = ResponseCookie.from("uuid_cliente", uuid)
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ofDays(365))
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieUuid.toString());

        LoginWebResult resultado = clienteWebService.login(dto, uuid);

        // session_token: HttpOnly, 7 días, mismos atributos que POST /web/sesion
        ResponseCookie cookieToken = ResponseCookie.from("session_token", resultado.tokenPlano())
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ofDays(7))
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieToken.toString());

        return ResponseEntity.ok(ApiResponse.exito(200, "Sesión iniciada correctamente", resultado.cuenta()));
    }

    // Cierra la sesión del cliente: invalida el token en el servidor y expira la cookie
    // session_token (Max-Age=0). La cookie uuid_cliente se conserva; es identidad de
    // dispositivo, no de sesión, y de ella cuelga el historial de pedidos del invitado.
    // Idempotente: responde 200 aunque no haya cookie activa.
    @PostMapping("/cuenta/logout")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request,
                                                    HttpServletResponse response) {
        // Invalidar primero: expirar solo la cookie dejaba el token vivo sus 7 días en BD,
        // así que bastaba conservarlo para seguir pidiendo como el cliente que cerró sesión.
        clienteWebService.logout(ClienteSessionFilter.extraerToken(request));

        ResponseCookie cookieToken = ResponseCookie.from("session_token", "")
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ZERO)
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieToken.toString());

        // También se retira la identidad del dispositivo. `uuid_cliente` dura un año y es
        // HttpOnly, y `resolverUuid()` la prefiere por encima del uuid que manda el front:
        // mientras siguiera puesta, el navegador no podía dejar de ser el mismo dispositivo
        // aunque generase un uuid nuevo, y el historial de quien cerró sesión se seguía
        // viendo. Al borrarla, la próxima POST /web/sesion da de alta un invitado limpio.
        ResponseCookie cookieUuid = ResponseCookie.from("uuid_cliente", "")
                .httpOnly(true)
                .secure(true)
                .sameSite("None")
                .maxAge(Duration.ZERO)
                .path("/")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookieUuid.toString());

        return ResponseEntity.ok(ApiResponse.exito(200, "Sesión cerrada correctamente", null));
    }

    // Solicita recuperación de contraseña; siempre responde 200 sin revelar si el correo existe (CA5)
    @PostMapping("/cuenta/recuperar-password")
    public ResponseEntity<ApiResponse<Void>> recuperarPassword(
            @RequestBody java.util.Map<String, String> body) {
        String correo = body.getOrDefault("correo", "");
        clienteWebService.solicitarRecuperacion(correo);
        return ResponseEntity.ok(ApiResponse.exito(200,
                "Si existe una cuenta con ese correo, recibirás las instrucciones de recuperación", null));
    }

    /**
     * Guarda el carrito web antes del checkout con Mercado Pago (MP Fase 3).
     *
     * <p>El body es un JSON opaco: el backend lo almacena sin parsear y el webhook
     * de MP lo lee al aprobarse el pago para construir el Pedido. Requiere sesión
     * web activa; {@link ClienteSessionFilter} resuelve el {@code uuid_cliente}
     * autenticado y el service lo usa como clave.</p>
     */
    @PatchMapping("/carrito")
    public ResponseEntity<ApiResponse<CarritoGuardadoResponseDTO>> guardarCarrito(
            @Valid @RequestBody CarritoWebRequestDTO dto,
            HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        clienteWebService.guardarCarrito(autenticado.getUuidCliente(), dto.getCarrito());
        return ResponseEntity.ok(ApiResponse.exito(200, "Carrito guardado correctamente",
                new CarritoGuardadoResponseDTO(true)));
    }

    // Recupera el carrito guardado del cliente; devuelve carrito=null si no hay checkout MP en vuelo.
    @GetMapping("/carrito")
    public ResponseEntity<ApiResponse<CarritoWebResponseDTO>> obtenerCarrito(HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        return ResponseEntity.ok(ApiResponse.exito(200, "Carrito obtenido correctamente",
                CarritoWebResponseDTO.builder()
                        .carrito(clienteWebService.obtenerCarrito(autenticado.getUuidCliente()))
                        .build()));
    }

    // Elimina el carrito guardado. Usado por el abandono explicito del checkout; el
    // webhook de MP tambien lo hara al crear el Pedido desde el carrito.
    @DeleteMapping("/carrito")
    public ResponseEntity<Void> eliminarCarrito(HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        clienteWebService.eliminarCarrito(autenticado.getUuidCliente());
        return ResponseEntity.noContent().build();
    }

    /**
     * Crea la preference de MercadoPago para el carrito guardado del cliente (MP Fase 3).
     *
     * <p>A diferencia de {@code POST /web/pagos/mercadopago/preference}, aqui NO existe
     * todavia un Pedido en BD: la preference se cotiza desde {@code cliente.carrito_activo}
     * (Card 134) y el Pedido se crea recien cuando el webhook reciba el pago aprobado
     * (Card 136). Requiere sesion web activa y un carrito previamente guardado.</p>
     */
    @PostMapping("/checkout/mercadopago")
    public ResponseEntity<ApiResponse<MercadoPagoPreferenceResponseDTO>> crearCheckoutMercadoPago(
            HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        // Cliente autenticado trae carritoActivo como columna de la tabla cliente — no hay lazy fetch
        MercadoPagoPreferenceResponseDTO preference =
                mercadoPagoService.crearPreferenceCarrito(autenticado, autenticado.getCarritoActivo());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.exito(201, "Preference de carrito creada", preference));
    }

    // Estado del checkout del cliente para polling post-pago MP (Card 137).
    // Siempre 200 — "pendiente" si hay carrito sin pedido, "creado" con idPedido si
    // el webhook ya creo el Pedido, "expirado" si no hay nada.
    @GetMapping("/checkout/estado")
    public ResponseEntity<ApiResponse<CheckoutEstadoResponseDTO>> consultarEstadoCheckout(
            HttpServletRequest request) {
        Cliente autenticado = (Cliente) request.getAttribute(ClienteSessionFilter.CLIENTE_ATTR);
        return ResponseEntity.ok(ApiResponse.exito(200, "Estado de checkout obtenido",
                clienteWebService.consultarEstadoCarrito(autenticado.getUuidCliente())));
    }

    /**
     * @deprecated Sin uso activo. El carrito web usa {@code GET /web/ofertas?tipoPedido=}
     * para listar las ofertas disponibles y el cliente las selecciona explícitamente (Web HU21 / CARD-14).
     * La auto-detección greedy fue desactivada en CARD-16.
     */
    @Deprecated
    @PostMapping("/ofertas/preview")
    public ResponseEntity<ApiResponse<List<OfertaPreviewResponseDTO>>> previewOfertas(
            @RequestBody OfertaPreviewRequestDTO dto) {
        return ResponseEntity.ok(ApiResponse.exito(200, "Preview de ofertas calculado",
                ofertaPreviewService.preview(dto)));
    }
}
