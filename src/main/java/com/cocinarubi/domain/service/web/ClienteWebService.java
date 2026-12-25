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
import com.cocinarubi.domain.service.CorreoService;
import com.cocinarubi.domain.service.RutaService;
import com.cocinarubi.event.web.AsociarPedidosEvent;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.domain.interfaces.web.LoginWebResult;
import com.cocinarubi.presentation.dto.web.ClienteWebRequestDTO;
import com.cocinarubi.presentation.dto.web.ClienteWebResponseDTO;
import com.cocinarubi.presentation.dto.web.LoginWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RegistroWebResponseDTO;
import com.cocinarubi.presentation.dto.web.ResetPasswordWebRequestDTO;
import com.cocinarubi.presentation.dto.web.RutaWebResponseDTO;
import com.cocinarubi.util.HashUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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

    private static final Logger log = LoggerFactory.getLogger(ClienteWebService.class);
    private static final int LOOKUP_LIMIT = 1;
    private static final int MAX_SIZE_ANONIMO = 5;

    private final ClienteRepository clienteRepository;
    private final RutaRepository rutaRepository;
    private final RutaService rutaService;
    private final PedidoRepository pedidoRepository;
    private final PedidoMapper pedidoMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final ClienteCuentaWebRepository cuentaClienteWebRepository;
    private final PasswordEncoder passwordEncoder;
    private final CorreoService correoService;
    private final String frontendBaseUrl;

    public ClienteWebService(ClienteRepository clienteRepository,
                             RutaRepository rutaRepository,
                             RutaService rutaService,
                             PedidoRepository pedidoRepository,
                             PedidoMapper pedidoMapper,
                             ApplicationEventPublisher eventPublisher,
                             ClienteCuentaWebRepository cuentaClienteWebRepository,
                             PasswordEncoder passwordEncoder,
                             CorreoService correoService,
                             @Value("${app.frontend-base-url}") String frontendBaseUrl) {
        this.clienteRepository = clienteRepository;
        this.rutaRepository = rutaRepository;
        this.rutaService = rutaService;
        this.pedidoRepository = pedidoRepository;
        this.pedidoMapper = pedidoMapper;
        this.eventPublisher = eventPublisher;
        this.cuentaClienteWebRepository = cuentaClienteWebRepository;
        this.passwordEncoder = passwordEncoder;
        this.correoService = correoService;
        this.frontendBaseUrl = frontendBaseUrl;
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
                        .build())
                .toList();
    }

    /**
     * Historial paginado del cliente. Si el dispositivo ya tiene una cuenta vinculada
     * (detectado vía el primer pedido con idUsuarioWeb no nulo), delega a la consulta
     * combinada que incluye todos los dispositivos de la cuenta; si no, usa solo el uuid.
     * La detección no requiere migración: aprovecha que AsociarPedidosEvent ya escribió
     * idUsuarioWeb en los pedidos anteriores del dispositivo.
     * Para dispositivos anónimos el size efectivo se limita a MAX_SIZE_ANONIMO
     * independientemente del valor solicitado, para que la restricción no pueda
     * bypassearse llamando directamente al endpoint con ?size=100.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<PedidoResponseDTO> ultimosPedidos(String uuidCliente, Pageable pageable) {
        // PedidoRepository: busca el primer pedido del dispositivo con idUsuarioWeb no nulo
        List<Integer> ids = pedidoRepository.findIdUsuarioWebByUuidCliente(
                uuidCliente, PageRequest.of(0, LOOKUP_LIMIT));
        if (!ids.isEmpty()) {
            return ultimosPedidosCuenta(uuidCliente, ids.get(0), pageable);
        }
        // Dispositivo anónimo: cap silencioso a MAX_SIZE_ANONIMO
        Pageable pageableAnonimo = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_SIZE_ANONIMO));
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

        // CA6: si el cliente informa su teléfono y la cuenta aún no tiene uno, se guarda
        String telefonoNormalizado = blancoANulo(dto.getTelefono());
        if (telefonoNormalizado != null && cuenta.getTelefono() == null) {
            cuenta.setTelefono(telefonoNormalizado);
            cuentaClienteWebRepository.save(cuenta);
        }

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
        clienteRepository.save(cliente);

        // Delega la publicación del evento a asociarPedidosAlRegistrarse, que tiene su propio
        // @Transactional; el listener @AFTER_COMMIT requiere una transacción activa al publicar.
        asociarPedidosAlRegistrarse(uuid, cuenta.getIdCuentaClienteWeb());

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
                    clienteRepository.save(cliente);
                });
    }

    /**
     * Solicita recuperación de contraseña (CA5).
     * Genera un token UUID, guarda su hash con expiración de 1h y envía el link al correo.
     * Responde siempre 200 sin revelar si el correo existe.
     */
    @Override
    @Transactional
    public void solicitarRecuperacion(String correo) {
        Optional<ClienteCuentaWeb> cuentaOpt = cuentaClienteWebRepository.findByCorreo(correo);
        if (cuentaOpt.isEmpty()) return;

        ClienteCuentaWeb cuenta = cuentaOpt.get();
        String tokenPlano = UUID.randomUUID().toString();
        cuenta.setResetTokenHash(HashUtils.sha256Hex(tokenPlano));
        cuenta.setResetTokenExpiracion(LocalDateTime.now().plusHours(1));
        cuentaClienteWebRepository.save(cuenta);

        // Envía el token plano como query param; en BD solo vive el hash.
        // El envío es best-effort: si el SMTP falla se loguea pero no se relanza,
        // preservando la promesa de responder siempre 200 sin revelar si el correo existe.
        String link = frontendBaseUrl + "/reset-password?token=" + tokenPlano;
        try {
            correoService.enviarResetPassword(correo, link);
        } catch (Exception e) {
            log.warn("No se pudo enviar el correo de reset a {}: {}", correo, e.getMessage());
        }
    }

    /**
     * Verifica el token de reset, hashea la nueva contraseña con BCrypt e invalida el token (CA5).
     * Lanza 400 si el token no existe, 422 si está expirado.
     */
    @Override
    @Transactional
    public void resetearPassword(ResetPasswordWebRequestDTO dto) {
        String hash = HashUtils.sha256Hex(dto.getToken());
        ClienteCuentaWeb cuenta = cuentaClienteWebRepository.findByResetTokenHash(hash)
                .orElseThrow(() -> new BusinessException("Token inválido", HttpStatus.BAD_REQUEST));

        if (cuenta.getResetTokenExpiracion() == null
                || cuenta.getResetTokenExpiracion().isBefore(LocalDateTime.now())) {
            throw new BusinessException("El token de recuperación ha expirado", HttpStatus.UNPROCESSABLE_ENTITY);
        }

        cuenta.setPasswordHash(passwordEncoder.encode(dto.getNuevaPassword()));
        // Invalida el token para que no pueda reutilizarse
        cuenta.setResetTokenHash(null);
        cuenta.setResetTokenExpiracion(null);
        cuentaClienteWebRepository.save(cuenta);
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
