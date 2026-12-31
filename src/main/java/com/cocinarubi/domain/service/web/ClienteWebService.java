package com.cocinarubi.domain.service.web;

import com.cocinarubi.dao.ClienteCuentaWebRepository;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.PedidoRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.ClienteCuentaWeb;
import com.cocinarubi.domain.interfaces.web.IClienteWebService;
import com.cocinarubi.domain.interfaces.web.SesionWebResult;
import com.cocinarubi.domain.mapper.PedidoMapper;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.event.web.AsociarPedidosEvent;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.web.CheckoutEstadoResponseDTO;
import com.cocinarubi.domain.interfaces.web.LoginWebResult;
import com.cocinarubi.presentation.dto.web.ClienteWebRequestDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebResponseDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import com.cocinarubi.util.HashUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Gestiona la sesión, rutas e historial de pedidos del cliente del carrito público.
 * Capa: Service — lógica de negocio del canal web.
 */
@Service
public class ClienteWebService implements IClienteWebService {

    private static final int MAX_SIZE_ANONIMO = 5;

    private final ClienteRepository clienteRepository;
    private final RutaRepository rutaRepository;
    private final RutaService rutaService;
    private final PedidoRepository pedidoRepository;
    private final PedidoMapper pedidoMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final ClienteCuentaWebRepository cuentaClienteWebRepository;
    private final PasswordEncoder passwordEncoder;

    public ClienteWebService(ClienteRepository clienteRepository,
                             RutaRepository rutaRepository,
                             RutaService rutaService,
                             PedidoRepository pedidoRepository,
                             PedidoMapper pedidoMapper,
                             ApplicationEventPublisher eventPublisher,
                             ClienteCuentaWebRepository cuentaClienteWebRepository,
                             PasswordEncoder passwordEncoder) {
        this.clienteRepository = clienteRepository;
        this.rutaRepository = rutaRepository;
        this.rutaService = rutaService;
        this.pedidoRepository = pedidoRepository;
        this.pedidoMapper = pedidoMapper;
        this.eventPublisher = eventPublisher;
        this.cuentaClienteWebRepository = cuentaClienteWebRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Crea o renueva la sesión de un visitante anónimo identificado por su {@code uuidCliente}.
     * Sin @Transactional en el método completo: cada llamada al repositorio corre en su
     * propia transacción, lo que permite capturar DataIntegrityViolationException del INSERT
     * sin marcar para rollback ninguna transacción externa.
     */
    @Override
    public SesionWebResult sesion(ClienteWebRequestDTO dto) {
        String huella = computarHuella(dto);
        LocalDateTime now = LocalDateTime.now();
        Optional<Cliente> existing = clienteRepository.findByUuidCliente(dto.getUuidCliente());

        // tokenPlano: se emite al cliente solo por cookie HttpOnly; en BD se guarda su hash.
        String tokenPlano;

        if (existing.isEmpty()) {
            tokenPlano = UUID.randomUUID().toString();
            Cliente nuevo = Cliente.builder()
                    .uuidCliente(dto.getUuidCliente())
                    .sessionTokenHash(HashUtils.sha256Hex(tokenPlano))
                    .tokenExpiracion(now.plusDays(7))
                    .huella(huella)
                    .userAgent(dto.getUserAgent())
                    .ipAddress(dto.getIpAddress())
                    .build();
            try {
                return new SesionWebResult(toResponseDTO(clienteRepository.save(nuevo)), tokenPlano);
            } catch (DataIntegrityViolationException e) {
                // Condición de carrera: una request concurrente ya insertó este UUID.
                // Re-consultamos y continuamos con la lógica de actualización.
                existing = clienteRepository.findByUuidCliente(dto.getUuidCliente());
            }
        }

        Cliente cliente = existing.orElseThrow(() ->
                new RuntimeException("No se pudo crear ni recuperar cliente uuid=" + dto.getUuidCliente()));

        boolean expirado = cliente.getTokenExpiracion() == null
                || cliente.getTokenExpiracion().isBefore(now);
        if (expirado) {
            tokenPlano = UUID.randomUUID().toString();
            cliente.setSessionTokenHash(HashUtils.sha256Hex(tokenPlano));
            cliente.setTokenExpiracion(now.plusDays(7));
            // Card 137: el session_token dura 7 dias; si expiro, cualquier
            // carritoUltimoIdPedido de un checkout anterior ya es ruido viejo que
            // confundiria al polling del nuevo cliente al re-entrar.
            cliente.setCarritoUltimoIdPedido(null);
        } else {
            // Token vigente: no podemos re-emitirlo (no lo tenemos en claro);
            // enviamos null para que el controller no sobrescriba la cookie existente.
            tokenPlano = null;
        }
        cliente.setHuella(huella);
        cliente.setUserAgent(dto.getUserAgent());
        cliente.setIpAddress(dto.getIpAddress());

        return new SesionWebResult(toResponseDTO(clienteRepository.save(cliente)), tokenPlano);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RutaWebResponseDTO> rutas() {
        return rutaRepository.findAll().stream()
                .filter(r -> r.isActive())
                .map(r -> RutaWebResponseDTO.builder()
                        .idRuta(r.getIdRuta())
                        .uuidRuta(r.getUuidRuta())
                        .nombre(r.getNombre())
                        .active(r.isActive())
                        .tarifaEnvio(r.getTarifaEnvio())
                        .idOrdenRuta(r.getOrdenRuta() != null ? r.getOrdenRuta().getIdOrdenRuta() : null)
                        // OrdenRuta: ventana horaria de reparto del grupo
                        .horaLlegadaDesde(r.getOrdenRuta() != null ? r.getOrdenRuta().getHoraLlegadaDesde() : null)
                        .horaLlegadaHasta(r.getOrdenRuta() != null ? r.getOrdenRuta().getHoraLlegadaHasta() : null)
                        .tiempoEstimadoMin(r.getOrdenRuta() != null ? r.getOrdenRuta().getTiempoEstimadoMin() : null)
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RutaWebResponseDTO> rutasPorUbicacion(double lat, double lng) {
        return rutaService.buscarPorUbicacion(lat, lng).stream()
                .map(r -> RutaWebResponseDTO.builder()
                        .idRuta(r.getIdRuta())
                        .uuidRuta(r.getUuidRuta())
                        .nombre(r.getNombre())
                        .active(r.isActive())
                        .tarifaEnvio(r.getTarifaEnvio())
                        .idOrdenRuta(r.getOrdenRuta() != null ? r.getOrdenRuta().getIdOrdenRuta() : null)
                        // OrdenRuta: ventana horaria de reparto del grupo
                        .horaLlegadaDesde(r.getOrdenRuta() != null ? r.getOrdenRuta().getHoraLlegadaDesde() : null)
                        .horaLlegadaHasta(r.getOrdenRuta() != null ? r.getOrdenRuta().getHoraLlegadaHasta() : null)
                        .tiempoEstimadoMin(r.getOrdenRuta() != null ? r.getOrdenRuta().getTiempoEstimadoMin() : null)
                        .build())
                .toList();
    }

    /**
     * Historial paginado del cliente. Si el dispositivo tiene una sesión de cuenta ABIERTA,
     * delega a la consulta combinada que incluye todos los dispositivos de la cuenta; si no,
     * usa solo el uuid y limita el resultado a MAX_SIZE_ANONIMO pedidos totales: se capa
     * {@code size} aunque pidan {@code ?size=100} y se devuelve página vacía para cualquier
     * {@code page > 0}, para que la restricción "últimos 5" no se pueda bypassear paginando
     * ni llamando al endpoint directamente.
     *
     * <p>La sesión se lee de {@code cliente.idCuentaClienteWeb}. Antes se deducía del primer
     * pedido con {@code idUsuarioWeb} no nulo, y como ese sello no se borra nunca, un
     * dispositivo que alguna vez inició sesión seguía viendo el historial completo de la
     * cuenta después de cerrarla, con el tope anónimo desactivado.</p>
     */
    @Override
    @Transactional(readOnly = true)
    public Page<PedidoResponseDTO> ultimosPedidos(String uuidCliente, Pageable pageable) {
        // ClienteRepository: la cuenta con sesión abierta en este dispositivo, o null si es invitado
        Integer idCuentaActiva = clienteRepository.findByUuidCliente(uuidCliente)
                .map(Cliente::getIdCuentaClienteWeb)
                .orElse(null);
        if (idCuentaActiva != null) {
            return ultimosPedidosCuenta(uuidCliente, idCuentaActiva, pageable);
        }
        // Dispositivo anónimo: cap total a MAX_SIZE_ANONIMO. Cualquier page > 0 devuelve
        // una página vacía con last=true para que el cliente deje de paginar; el frontend
        // ya oculta "Ver más" para anónimos, esto cierra el bypass vía API directa.
        Pageable pageableAnonimo = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_SIZE_ANONIMO));
        if (pageableAnonimo.getPageNumber() > 0) {
            return Page.empty(pageableAnonimo);
        }
        return pedidoRepository
                .findPorUuidClientePaginado(uuidCliente, pageableAnonimo)
                .map(pedidoMapper::toResponseDTO);
    }

    /**
     * Historial combinado paginado: pedidos del dispositivo actual más los de cualquier
     * dispositivo previo cuyos pedidos ya fueron reclamados por esta cuenta.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<PedidoResponseDTO> ultimosPedidosCuenta(String uuidCliente, Integer idUsuarioWeb,
                                                        Pageable pageable) {
        return pedidoRepository
                .findPorUuidClienteOIdUsuarioWeb(uuidCliente, idUsuarioWeb, pageable)
                .map(pedidoMapper::toResponseDTO);
    }

    /**
     * Publica AsociarPedidosEvent dentro de una transacción para que el listener
     * se dispare correctamente en AFTER_COMMIT. Debe llamarse desde el service de
     * registro (HU22) o de login (HU23) como última línea de su método transaccional.
     */
    @Override
    @Transactional
    public void asociarPedidosAlRegistrarse(String uuidCliente, Integer idUsuarioWeb) {
        if (uuidCliente == null || uuidCliente.isBlank() || idUsuarioWeb == null) return;
        // AsociarPedidosListener: ejecuta el bulk UPDATE AFTER_COMMIT en transacción propia
        eventPublisher.publishEvent(new AsociarPedidosEvent(this, uuidCliente, idUsuarioWeb));
    }

    /**
     * Crea una cuenta web con correo y contraseña (BCrypt). Si el correo ya existe
     * lanza 409. Al terminar publica {@link AsociarPedidosEvent} dentro de la misma
     * transacción para que el listener asocie los pedidos previos del dispositivo
     * después del commit (CA7 de HU22).
     */
    @Override
    @Transactional
    public RegistroWebResponseDTO registrar(RegistroWebRequestDTO dto) {
        if (cuentaClienteWebRepository.existsByCorreo(dto.getCorreo())) {
            throw new BusinessException("Ya existe una cuenta con ese correo", HttpStatus.CONFLICT);
        }
        ClienteCuentaWeb cuenta = ClienteCuentaWeb.builder()
                .correo(dto.getCorreo())
                .passwordHash(passwordEncoder.encode(dto.getPassword()))
                .nombre(dto.getNombre())
                // Snapshot de lo que el cliente ya tenía como invitado (CA3). Se guarda
                // null en vez de cadena vacía para que el login distinga "no hay nada
                // guardado" de "hay un valor y está vacío", y no pise los datos locales.
                .telefono(blancoANulo(dto.getTelefono()))
                .direccion(blancoANulo(dto.getDireccion()))
                .carritoActivo(blancoANulo(dto.getCarritoActivo()))
                .activo(true)
                .fechaCreacion(LocalDateTime.now())
                .build();
        try {
            cuenta = cuentaClienteWebRepository.save(cuenta);
        } catch (DataIntegrityViolationException e) {
            // Condición de carrera: request concurrente insertó el mismo correo antes que esta.
            throw new BusinessException("Ya existe una cuenta con ese correo", HttpStatus.CONFLICT);
        }

        // Reclama los pedidos del dispositivo para esta nueva cuenta (AFTER_COMMIT via evento)
        if (dto.getUuidCliente() != null && !dto.getUuidCliente().isBlank()) {
            eventPublisher.publishEvent(
                    new AsociarPedidosEvent(this, dto.getUuidCliente(), cuenta.getIdCuentaClienteWeb()));

            // Registrarse deja la sesión abierta en este dispositivo, igual que el login:
            // sin esto el recién registrado contaría como invitado y vería solo 5 pedidos.
            final Integer idCuenta = cuenta.getIdCuentaClienteWeb();
            clienteRepository.findByUuidCliente(dto.getUuidCliente())
                    .ifPresent(cliente -> {
                        cliente.setIdCuentaClienteWeb(idCuenta);
                        clienteRepository.save(cliente);
                    });
        }
        return aResponseDTO(cuenta);
    }

    private ClienteWebResponseDTO toResponseDTO(Cliente c) {
        return ClienteWebResponseDTO.builder()
                .idCliente(c.getIdCliente())
                .uuidCliente(c.getUuidCliente())
                .tokenExpiracion(c.getTokenExpiracion())
                .codigoCliente(c.getCodigoCliente())
                .ubicacionLatitud(c.getUbicacionLatitud())
                .ubicacionLongitud(c.getUbicacionLongitud())
                .nombre(c.getNombre())
                .direccionCliente(c.getDireccionCliente())
                .telefono(c.getTelefono())
                .idRuta(c.getRuta() != null ? c.getRuta().getIdRuta() : null)
                .build();
    }

    private String computarHuella(ClienteWebRequestDTO dto) {
        String raw = String.join("|",
                nullSafe(dto.getUserAgent()),
                String.valueOf(dto.getScreenWidth()),
                String.valueOf(dto.getScreenHeight()),
                nullSafe(dto.getTimezone()),
                nullSafe(dto.getLanguage()),
                String.valueOf(dto.getColorDepth())
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Autentica con correo y contraseña. Renueva el session_token del dispositivo
     * y delega la asociación de pedidos a {@link #asociarPedidosAlRegistrarse}.
     * Sin @Transactional global: igual que sesion(), para que el catch de race
     * condition en la creación del Cliente funcione correctamente.
     */
    @Override
    public LoginWebResult login(LoginWebRequestDTO dto, String uuidCliente) {
        // Mismo mensaje para correo inexistente, contraseña incorrecta y cuenta inactiva (CA2)
        ClienteCuentaWeb cuenta = cuentaClienteWebRepository.findByCorreo(dto.getCorreo())
                .filter(c -> c.isActivo() && passwordEncoder.matches(dto.getPassword(), c.getPasswordHash()))
                .orElseThrow(() -> new BusinessException("Correo o contraseña incorrectos", HttpStatus.UNAUTHORIZED));

        // Resuelve el UUID del dispositivo: cookie > body > nuevo
        String uuid = (uuidCliente != null && !uuidCliente.isBlank()) ? uuidCliente
                : (dto.getUuidCliente() != null && !dto.getUuidCliente().isBlank()) ? dto.getUuidCliente()
                : UUID.randomUUID().toString();

        LocalDateTime now = LocalDateTime.now();
        String tokenPlano = UUID.randomUUID().toString();

        // Busca o crea el Cliente del dispositivo y renueva su session_token
        Cliente cliente;
        Optional<Cliente> existing = clienteRepository.findByUuidCliente(uuid);
        if (existing.isPresent()) {
            cliente = existing.get();
        } else {
            cliente = Cliente.builder()
                    .uuidCliente(uuid)
                    .sessionTokenHash(HashUtils.sha256Hex(tokenPlano))
                    .tokenExpiracion(now.plusDays(7))
                    .build();
            try {
                cliente = clienteRepository.save(cliente);
            } catch (DataIntegrityViolationException e) {
                // Carrera: otro hilo insertó el mismo UUID justo antes.
                cliente = clienteRepository.findByUuidCliente(uuid)
                        .orElseThrow(() -> new RuntimeException("No se pudo crear ni recuperar cliente uuid=" + uuid));
            }
        }
        cliente.setSessionTokenHash(HashUtils.sha256Hex(tokenPlano));
        cliente.setTokenExpiracion(now.plusDays(7));
        // Marca la sesión como autenticada: es lo que lee ultimosPedidos() para decidir si este
        // dispositivo ve el historial completo de la cuenta o solo los últimos 5 como invitado.
        cliente.setIdCuentaClienteWeb(cuenta.getIdCuentaClienteWeb());
        clienteRepository.save(cliente);

        // Reclama los pedidos que el dispositivo hizo como invitado.
        //
        // Antes esto llamaba a asociarPedidosAlRegistrarse(), confiando en su @Transactional.
        // No funcionaba: al ser una llamada del objeto a sí mismo no pasa por el proxy de
        // Spring, así que la anotación no se aplicaba, no había transacción activa y el
        // listener @TransactionalEventListener(AFTER_COMMIT) descartaba el evento en silencio.
        // Resultado: ningún login asociaba nada y el historial cross-device quedaba vacío.
        // PedidoRepository: bulk UPDATE @Transactional propio; no toca los ya reclamados por otra cuenta
        pedidoRepository.asociarPedidosAUsuarioWeb(uuid, cuenta.getIdCuentaClienteWeb());

        // Registra el teléfono que el cliente cargó en el formulario de login (CA6).
        //
        // Solo se escribe si vino con algo: `blancoANulo` deja null el campo vacío que
        // manda el front cuando no se completó, y en ese caso no se pisa el que la
        // cuenta ya tenía. Un login no es forma de borrar un dato de contacto.
        String telefonoNuevo = blancoANulo(dto.getTelefono());
        if (telefonoNuevo != null && !telefonoNuevo.equals(cuenta.getTelefono())) {
            cuenta.setTelefono(telefonoNuevo);
            cuentaClienteWebRepository.save(cuenta);
        }

        // El snapshot viaja en la respuesta del login para que el front restaure
        // contacto y carrito al entrar desde otro dispositivo (CA4).
        return new LoginWebResult(aResponseDTO(cuenta), tokenPlano);
    }

    /**
     * Invalida el token de sesión del cliente web.
     *
     * <p>Idempotente a propósito: el logout del front puede llegar sin cookie —por ejemplo
     * si el token ya venció— y eso no es un error que haya que reportarle al cliente.
     */
    @Override
    @Transactional
    public void logout(String tokenPlano) {
        if (tokenPlano == null || tokenPlano.isBlank()) return;

        clienteRepository.findBySessionTokenHash(HashUtils.sha256Hex(tokenPlano))
                .ifPresent(cliente -> {
                    // Se vence la fecha en vez de borrar el hash: `session_token_hash` es
                    // NOT NULL y UNIQUE, y `ClienteSessionFilter` ya rechaza todo token cuya
                    // `token_expiracion` quede en el pasado. Además `sesion()` emite uno nuevo
                    // justo cuando encuentra el anterior vencido, así que el invitado sigue
                    // pidiendo con el mismo `uuid_cliente` y no pierde su historial.
                    cliente.setTokenExpiracion(LocalDateTime.now().minusSeconds(1));
                    // Cierra la sesión de cuenta: a partir de aquí el dispositivo vuelve a ser
                    // un invitado y ultimosPedidos() le aplica el tope de 5 sobre sus propios
                    // pedidos, en vez de darle el historial completo de la cuenta.
                    cliente.setIdCuentaClienteWeb(null);
                    clienteRepository.save(cliente);
                });
    }

    /**
     * Solicita recuperación de contraseña.
     * Responde siempre sin revelar si el correo existe (CA5).
     * El envío de email es un stub hasta que se configure la infraestructura de mail.
     */
    @Override
    public void solicitarRecuperacion(String correo) {
        // Consulta silenciosa: se ignora si existe o no para no revelar el dato.
        cuentaClienteWebRepository.findByCorreo(correo);
    }

    /**
     * Guarda el carrito web del cliente antes del checkout MP (Fase 3).
     * El contenido se trata como blob opaco: se almacena y recupera sin parsear.
     * El webhook de MP lo deserializa al crear el Pedido tras aprobarse el pago.
     *
     * <p>Al iniciar un nuevo checkout se limpia {@code carritoUltimoIdPedido} del
     * ciclo anterior (Card 137): sin esto, el polling del frontend seguiria viendo
     * "creado" con el idPedido viejo mientras el nuevo carrito aun no fue pagado.</p>
     */
    @Override
    @Transactional
    public void guardarCarrito(String uuidCliente, String carritoJson) {
        Cliente cliente = cargarCarritoTitular(uuidCliente);
        cliente.setCarritoActivo(carritoJson);
        cliente.setCarritoUltimoIdPedido(null);
        clienteRepository.save(cliente);
    }

    @Override
    @Transactional(readOnly = true)
    public String obtenerCarrito(String uuidCliente) {
        return cargarCarritoTitular(uuidCliente).getCarritoActivo();
    }

    /**
     * Elimina el carrito guardado. Tambien limpia {@code carritoUltimoIdPedido}:
     * un DELETE explicito significa "descartar el estado del checkout", y mantener
     * el puntero al pedido anterior dejaria al polling respondiendo "creado" para
     * un carrito que el cliente ya descarto (Card 137).
     */
    @Override
    @Transactional
    public void eliminarCarrito(String uuidCliente) {
        Cliente cliente = cargarCarritoTitular(uuidCliente);
        if (cliente.getCarritoActivo() == null && cliente.getCarritoUltimoIdPedido() == null) return;
        cliente.setCarritoActivo(null);
        cliente.setCarritoUltimoIdPedido(null);
        clienteRepository.save(cliente);
    }

    /**
     * Devuelve el estado del checkout del cliente para polling post-pago MP.
     * Siempre responde 200. Usado por {@code GET /web/checkout/estado} (Card 137).
     */
    @Override
    @Transactional(readOnly = true)
    public CheckoutEstadoResponseDTO consultarEstadoCarrito(String uuidCliente) {
        Cliente cliente = cargarCarritoTitular(uuidCliente);
        Long idPedido = cliente.getCarritoUltimoIdPedido();
        if (idPedido != null) {
            return CheckoutEstadoResponseDTO.builder().estado("creado").idPedido(idPedido).build();
        }
        if (cliente.getCarritoActivo() != null) {
            return CheckoutEstadoResponseDTO.builder().estado("pendiente").build();
        }
        return CheckoutEstadoResponseDTO.builder().estado("expirado").build();
    }

    /**
     * ClienteSessionFilter garantiza que el Cliente autenticado existe antes de
     * llegar al controller, pero el service es agnóstico a quién lo invoca
     * (p. ej. el webhook de MP). Si el uuid no corresponde a ningún Cliente es
     * una violación de invariante del lado servidor — se corta duro.
     */
    private Cliente cargarCarritoTitular(String uuidCliente) {
        return clienteRepository.findByUuidCliente(uuidCliente)
                .orElseThrow(() -> new BusinessException(
                        "Cliente no encontrado para uuid=" + uuidCliente,
                        HttpStatus.NOT_FOUND));
    }

    private static String nullSafe(String s) {
        return s != null ? s : "";
    }

    /**
     * Normaliza a null lo que viene vacío o en blanco. El front manda cadenas vacías
     * cuando el invitado no cargó nada, y guardarlas haría que el login devolviera
     * "" en vez de null: el front lo tomaría como un dato real del servidor y pisaría
     * los datos locales con nada (CA5).
     */
    private static String blancoANulo(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    /** Respuesta pública de la cuenta, compartida por registro y login. */
    private static RegistroWebResponseDTO aResponseDTO(ClienteCuentaWeb cuenta) {
        return RegistroWebResponseDTO.builder()
                .idCuentaClienteWeb(cuenta.getIdCuentaClienteWeb())
                .correo(cuenta.getCorreo())
                .nombre(cuenta.getNombre())
                .telefono(cuenta.getTelefono())
                .direccion(cuenta.getDireccion())
                .carritoActivo(cuenta.getCarritoActivo())
                .build();
    }
}
